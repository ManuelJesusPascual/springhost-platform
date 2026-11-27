#!/bin/bash

# Script to set up SpringHost platform on a fresh Ubuntu server

set -e  # Exit on error

GREEN='\033[0;32m'
RED='\033[0;31m'
NC='\033[0m'

log_info() {
    echo -e "${GREEN}[INSTALL]${NC} $1"
}

log_error() {
    echo -e "${RED}[ERROR]${NC} $1"
}

# Check if running as root
if [ "$EUID" -ne 0 ]; then 
    log_error "Please run as root (use sudo)"
    exit 1
fi

log_info "Installing SpringHost platform on Ubuntu server..."

# Update system
log_info "Updating system packages..."
apt-get update
apt-get upgrade -y

# Install Docker
if ! command -v docker &> /dev/null; then
    log_info "Installing Docker..."
    curl -fsSL https://get.docker.com | sh
    systemctl enable docker
    systemctl start docker
else
    log_info "Docker already installed ✓"
fi

# Install Docker Compose
if ! command -v docker-compose &> /dev/null; then
    log_info "Installing Docker Compose..."
    apt-get install -y docker-compose-plugin
else
    log_info "Docker Compose already installed ✓"
fi

# Install Git
if ! command -v git &> /dev/null; then
    log_info "Installing Git..."
    apt-get install -y git
else
    log_info "Git already installed ✓"
fi

# Create springhost user (non-root for security)
if ! id "springhost" &>/dev/null; then
    log_info "Creating springhost user..."
    useradd -m -s /bin/bash springhost
    usermod -aG docker springhost
else
    log_info "User 'springhost' already exists ✓"
fi

# Create directory structure
log_info "Creating directory structure..."
mkdir -p /opt/springhost
chown -R springhost:springhost /opt/springhost

# Create Docker network
log_info "Creating Docker network..."
docker network create springhost-network 2>/dev/null || log_info "Network already exists ✓"

# Enable BuildKit globally
log_info "Enabling Docker BuildKit..."
mkdir -p /etc/docker
cat > /etc/docker/daemon.json <<EOF
{
  "features": {
    "buildkit": true
  }
}
EOF
systemctl restart docker

log_info "✅ Server setup complete!"
log_info ""
log_info "Next steps:"
log_info "  1. Upload your springhost-platform/ directory to /opt/springhost/"
log_info "  2. su - springhost"
log_info "  3. cd /opt/springhost/docker && docker-compose up -d"
log_info "  4. cd /opt/springhost/deployment && ./deploy.sh <git_url> <branch>"