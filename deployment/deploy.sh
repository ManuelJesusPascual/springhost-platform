#!/bin/bash

# Colors for output
RED='\033[0;31m'
GREEN='\033[0;32m'
YELLOW='\033[1;33m'
NC='\033[0m' # No Color

# Function to print colored output
log_info() {
    echo -e "${GREEN}[INFO]${NC} $1"
}

log_error() {
    echo -e "${RED}[ERROR]${NC} $1"
}

log_warn() {
    echo -e "${YELLOW}[WARN]${NC} $1"
}

# Check arguments
if [ $# -lt 2 ]; then
    log_error "Usage: ./deploy.sh <git_url> <branch> [subdomain]"
    log_error "Example: ./deploy.sh https://github.com/user/repo main myapp"
    exit 1
fi

GIT_URL=$1
BRANCH=$2
SUBDOMAIN=${3:-}
CONTAINER_NAME_ARG=${4:-}

# Validate input again here: these values reach git, file paths and the Nginx config
if [[ ! "$GIT_URL" =~ ^https://[A-Za-z0-9.-]+(:[0-9]{1,5})?/[A-Za-z0-9._~/-]+$ ]]; then
    log_error "Invalid Git URL (only public https:// URLs are allowed): $GIT_URL"
    exit 1
fi
if [[ ! "$BRANCH" =~ ^[A-Za-z0-9_][A-Za-z0-9._/-]*$ || "$BRANCH" == *..* ]]; then
    log_error "Invalid branch name: $BRANCH"
    exit 1
fi
if [ -n "$SUBDOMAIN" ] && [[ ! "${SUBDOMAIN%.localhost}" =~ ^[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?$ ]]; then
    log_error "Invalid subdomain: $SUBDOMAIN"
    exit 1
fi
if [ -n "$CONTAINER_NAME_ARG" ] && [[ ! "$CONTAINER_NAME_ARG" =~ ^[a-z0-9][a-z0-9-]*$ ]]; then
    log_error "Invalid container name: $CONTAINER_NAME_ARG"
    exit 1
fi

# Generate unique app ID
APP_ID="app-$(date +%s)-$(shuf -i 1000-9999 -n 1)"

if [ -n "$CONTAINER_NAME_ARG" ]; then
    APP_ID="$CONTAINER_NAME_ARG"
    CONTAINER_NAME="$CONTAINER_NAME_ARG"
else
    APP_ID="app-$(date +%s)-$(shuf -i 1000-9999 -n 1)"
    CONTAINER_NAME=$APP_ID
fi

# If no subdomain provided, use app ID
if [ -z "$SUBDOMAIN" ]; then
    SUBDOMAIN="${APP_ID}.localhost"
else
    # Ensure .localhost suffix
    if [[ ! "$SUBDOMAIN" =~ \.localhost$ ]]; then
        SUBDOMAIN="${SUBDOMAIN}.localhost"
    fi
fi

DEPLOY_DIR="../apps/deployed/$APP_ID"
SUBDOMAIN_CONF_NAME="${SUBDOMAIN%.localhost}"
NGINX_CONF="../docker/nginx/sites-enabled/${SUBDOMAIN_CONF_NAME}.conf"

# Check if subdomain already exists
if [ -f "$NGINX_CONF" ]; then
    log_error "❌ Subdomain '$SUBDOMAIN' is already in use!"
    log_error ""
    log_error "Existing apps:"
    ls -1 ../docker/nginx/sites-enabled/*.conf 2>/dev/null | xargs -n1 basename | sed 's/.conf$//' || echo "  (none)"
    log_error ""
    log_error "Choose a different subdomain or delete the existing app first."
    exit 1
fi

log_info "Starting deployment..."
log_info "App ID: $APP_ID"
log_info "Git URL: $GIT_URL"
log_info "Branch: $BRANCH"
log_info "Subdomain: $SUBDOMAIN"

# Step 1: Clone repository
log_info "Cloning repository..."
mkdir -p "$DEPLOY_DIR"
git clone --branch "$BRANCH" --depth 1 -- "$GIT_URL" "$DEPLOY_DIR" 2>&1

if [ $? -ne 0 ]; then
    log_error "Failed to clone repository"
    rm -rf "$DEPLOY_DIR"
    exit 1
fi

# Step 2: Detect project type and Java version
log_info "Detecting project type..."
if [ -f "$DEPLOY_DIR/pom.xml" ]; then
    PROJECT_TYPE="maven"
    log_info "Detected Maven project"
    
    # Detect Java version from pom.xml
    JAVA_VERSION=$(grep -oP '<java.version>\K[^<]+' "$DEPLOY_DIR/pom.xml" | head -1)
    if [ -z "$JAVA_VERSION" ]; then
        JAVA_VERSION=$(grep -oP '<maven.compiler.target>\K[^<]+' "$DEPLOY_DIR/pom.xml" | head -1)
    fi
    
elif [ -f "$DEPLOY_DIR/build.gradle" ] || [ -f "$DEPLOY_DIR/build.gradle.kts" ]; then
    PROJECT_TYPE="gradle"
    log_info "Detected Gradle project"
    
    # Detect Java version from build.gradle
    JAVA_VERSION=$(grep -oP 'sourceCompatibility.*['\''"]?\K[0-9]+' "$DEPLOY_DIR/build.gradle" | head -1)
else
    log_error "Not a Spring Boot project (no pom.xml or build.gradle found)"
    rm -rf "$DEPLOY_DIR"
    exit 1
fi

# Default to 17 if not detected
JAVA_VERSION=${JAVA_VERSION:-17}
log_info "Java version: $JAVA_VERSION"

# Step 3: Create Dockerfile if not exists
if [ ! -f "$DEPLOY_DIR/Dockerfile" ]; then
    log_warn "No Dockerfile found, creating one for Java $JAVA_VERSION..."
    cp templates/Dockerfile.spring-boot "$DEPLOY_DIR/Dockerfile"
fi

# Step 4: Build Docker image with Java version
log_info "Building Docker image (this may take a few minutes)..."
docker build -t "$APP_ID" --build-arg JAVA_VERSION="$JAVA_VERSION" "$DEPLOY_DIR" 2>&1

if [ $? -ne 0 ]; then
    log_error "Failed to build Docker image"
    rm -rf "$DEPLOY_DIR"
    exit 1
fi

# Step 5: Run container
log_info "Starting container..."
docker run -d \
    --name "$CONTAINER_NAME" \
    --network springhost-network \
    -e SERVER_PORT=8080 \
    -e JAVA_OPTS="-Xmx512m -Xms256m" \
    --restart unless-stopped \
	--label app.git_url="$GIT_URL" \
    --label app.branch="$BRANCH" \
    --label app.java_version="$JAVA_VERSION" \
    --label app.subdomain="$SUBDOMAIN" \
    --label app.deployed_at="$(date -Iseconds)" \
    "$APP_ID" 2>&1

if [ $? -ne 0 ]; then
    log_error "Failed to start container"
    docker rmi "$APP_ID"
    rm -rf "$DEPLOY_DIR"
    exit 1
fi

# Step 6: Generate Nginx config
log_info "Generating Nginx configuration..."
cat templates/nginx-site.conf | \
    sed "s/{{SUBDOMAIN}}/$SUBDOMAIN/g" | \
    sed "s/{{CONTAINER_NAME}}/$CONTAINER_NAME/g" \
    > "$NGINX_CONF"

# Ensure file is written to disk
sync

# Wait until Nginx can see the file
log_info "Waiting for Nginx to detect config..."
MAX_WAIT=15
WAIT_COUNT=0
while ! docker exec nginx-proxy test -f "/etc/nginx/sites-enabled/${SUBDOMAIN_CONF_NAME}.conf" 2>/dev/null; do
    sleep 1
    WAIT_COUNT=$((WAIT_COUNT + 1))
    if [ $WAIT_COUNT -ge $MAX_WAIT ]; then
        log_error "Timeout waiting for Nginx config file"
        docker stop "$CONTAINER_NAME"
        docker rm "$CONTAINER_NAME"
        docker rmi "$APP_ID"
        rm -f "$NGINX_CONF"
        rm -rf "$DEPLOY_DIR"
        exit 1
    fi
done

log_info "Nginx config file detected, testing..."

# Step 7: Reload Nginx
log_info "Reloading Nginx..."
docker exec nginx-proxy nginx -t 2>&1

if [ $? -ne 0 ]; then
    log_error "Nginx configuration test failed"
    docker stop "$CONTAINER_NAME"
    docker rm "$CONTAINER_NAME"
    docker rmi "$APP_ID"
    rm -f "$NGINX_CONF"
    rm -rf "$DEPLOY_DIR"
    exit 1
fi

docker exec nginx-proxy nginx -s reload

# Step 8: Wait for app to be healthy
log_info "Waiting for app to be healthy..."
sleep 15

# Test health endpoint through the proxy (NGINX_HOST is nginx-proxy inside the API container)
HEALTH_CHECK=$(curl -s -o /dev/null -w "%{http_code}" -H "Host: $SUBDOMAIN" "http://${NGINX_HOST:-localhost}/health" 2>/dev/null)

if [ "$HEALTH_CHECK" = "200" ]; then
    log_info "✅ Deployment successful!"
    log_info ""
    log_info "App details:"
    log_info "  URL: http://$SUBDOMAIN"
    log_info "  App ID: $APP_ID"
    log_info "  Container: $CONTAINER_NAME"
    log_info "  Java: $JAVA_VERSION"
    log_info ""
    log_info "Management:"
    log_info "  Logs: docker logs $CONTAINER_NAME"
    log_info "  Stop: docker stop $CONTAINER_NAME"
    log_info "  Start: docker start $CONTAINER_NAME"
    
    # Save deployment info
    DEPLOY_INFO="{\"app_id\":\"$APP_ID\",\"subdomain\":\"$SUBDOMAIN\",\"container\":\"$CONTAINER_NAME\",\"git_url\":\"$GIT_URL\",\"branch\":\"$BRANCH\",\"java_version\":\"$JAVA_VERSION\",\"deployed_at\":\"$(date -Iseconds)\"}"
else
    log_warn "App deployed but health check failed (HTTP $HEALTH_CHECK)"
    log_warn "The app might still be starting up."
    log_warn "Check logs: docker logs $CONTAINER_NAME"
    log_warn "Try accessing: http://$SUBDOMAIN"
fi

# Step 9: Actualizar registro de apps
log_info "Actualizando registro de apps..."
./sync-registry.sh

exit 0