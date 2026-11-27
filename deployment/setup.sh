#!/bin/bash

GREEN='\033[0;32m'
YELLOW='\033[1;33m'
NC='\033[0m'

log_info() {
    echo -e "${GREEN}[SETUP]${NC} $1"
}

log_warn() {
    echo -e "${YELLOW}[WARN]${NC} $1"
}

log_info "Setting up SpringHost platform..."

# Create Docker network if not exists
if docker network inspect springhost-network >/dev/null 2>&1; then
    log_info "Network 'springhost-network' already exists"
else
    log_info "Creating Docker network 'springhost-network'..."
    docker network create springhost-network
fi

# If docker-compose is running, reconnect nginx to network
if docker ps | grep -q nginx-proxy; then
    log_warn "Nginx is running, reconnecting to network..."
    docker network connect springhost-network nginx-proxy 2>/dev/null || log_info "Already connected"
fi

# Create required directories
log_info "Creating directory structure..."
mkdir -p ../apps/deployed
mkdir -p ../docker/nginx/sites-enabled
mkdir -p templates

# Initialize deployed apps registry
if [ ! -f "deployed-apps.json" ]; then
    log_info "Creating deployed-apps.json..."
    echo "[]" > deployed-apps.json
fi

# Check Docker Buildx (optional but recommended)
if ! docker buildx version >/dev/null 2>&1; then
    log_warn "Docker Buildx not found. Consider installing it for better build performance."
    log_warn "See: https://docs.docker.com/build/install-buildx/"
else
    log_info "Docker Buildx is installed ✓"
fi

log_info "✅ Setup complete!"
log_info "Next steps:"
log_info "  1. cd ../docker && docker-compose up -d"
log_info "  2. cd ../deployment && ./deploy.sh <git_url> <branch> [subdomain]"