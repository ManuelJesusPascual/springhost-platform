#!/bin/bash

OUTPUT_FILE="deployed-apps.json"

# Colores
RED='\033[0;31m'
GREEN='\033[0;32m'
YELLOW='\033[1;33m'
NC='\033[0m'

# Funciones de log
log_info() { echo -e "${GREEN}[INFO]${NC} $1"; }
log_warn() { echo -e "${YELLOW}[WARN]${NC} $1"; }
log_error() { echo -e "${RED}[ERROR]${NC} $1"; }

# Generar el registro si no existe
if [ ! -f "$OUTPUT_FILE" ]; then
    ./sync-registry.sh >/dev/null
fi

# Buscar app por subdomain
get_app() {
    SUBDOMAIN="$1"
    jq -r --arg sub "$SUBDOMAIN" '.[] | select(.subdomain==$sub)' "$OUTPUT_FILE"
}

# Verificar argumento
COMMAND=$1
ARG=$2

if [ -n "$ARG" ] && [[ ! "$ARG" =~ ^[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?$ ]]; then
    log_error "Subdomain inválido: $ARG"
    exit 1
fi

case "$COMMAND" in
    list)
        jq -r '.[] | "\(.subdomain) → \(.container_name) (\(.status))"' "$OUTPUT_FILE"
        ;;
        
    info)
        if [ -z "$ARG" ]; then
            log_error "Uso: $0 info <subdomain>"
            exit 1
        fi
        APP_JSON=$(get_app "$ARG")
        if [ -z "$APP_JSON" ]; then
            log_error "App '$ARG' no encontrada."
            exit 1
        fi
        echo "$APP_JSON" | jq
        ;;
        
    logs)
        if [ -z "$ARG" ]; then
            log_error "Uso: $0 logs <subdomain>"
            exit 1
        fi
        APP_JSON=$(get_app "$ARG")
        if [ -z "$APP_JSON" ]; then
            log_error "App '$ARG' no encontrada."
            exit 1
        fi
        CONTAINER=$(echo "$APP_JSON" | jq -r '.container_name')
        docker logs -f "$CONTAINER"
        ;;
        
    start)
        if [ -z "$ARG" ]; then
            log_error "Uso: $0 start <subdomain>"
            exit 1
        fi
        APP_JSON=$(get_app "$ARG")
        if [ -z "$APP_JSON" ]; then
            log_error "App '$ARG' no encontrada."
            exit 1
        fi
        CONTAINER=$(echo "$APP_JSON" | jq -r '.container_name')
        docker start "$CONTAINER"
        log_info "Contenedor '$CONTAINER' arrancado."
        ./sync-registry.sh
        ;;
        
    stop)
        if [ -z "$ARG" ]; then
            log_error "Uso: $0 stop <subdomain>"
            exit 1
        fi
        APP_JSON=$(get_app "$ARG")
        if [ -z "$APP_JSON" ]; then
            log_error "App '$ARG' no encontrada."
            exit 1
        fi
        CONTAINER=$(echo "$APP_JSON" | jq -r '.container_name')
        docker stop "$CONTAINER"
        log_info "Contenedor '$CONTAINER' detenido."
        ./sync-registry.sh
        ;;
        
    restart)
        if [ -z "$ARG" ]; then
            log_error "Uso: $0 restart <subdomain>"
            exit 1
        fi
        APP_JSON=$(get_app "$ARG")
        if [ -z "$APP_JSON" ]; then
            log_error "App '$ARG' no encontrada."
            exit 1
        fi
        CONTAINER=$(echo "$APP_JSON" | jq -r '.container_name')
        docker restart "$CONTAINER"
        log_info "Contenedor '$CONTAINER' reiniciado."
        ./sync-registry.sh
        ;;
        
    delete)
        if [ -z "$ARG" ]; then
            log_error "Uso: $0 delete <subdomain>"
            exit 1
        fi
        APP_JSON=$(get_app "$ARG")
        if [ -z "$APP_JSON" ]; then
            # Idempotente: un deploy fallido ya limpió sus recursos
            log_warn "App '$ARG' no encontrada en el registro, nada que borrar."
            exit 0
        fi
        CONTAINER=$(echo "$APP_JSON" | jq -r '.container_name')
        # Leer la imagen antes de borrar el contenedor
        IMAGE=$(docker inspect -f '{{.Config.Image}}' "$CONTAINER" 2>/dev/null)
        docker stop "$CONTAINER" >/dev/null 2>&1
        docker rm "$CONTAINER" >/dev/null 2>&1
        [ -n "$IMAGE" ] && docker rmi "$IMAGE" >/dev/null 2>&1
        # Remove deployed code
        DEPLOY_DIR="../apps/deployed/$CONTAINER"
        [ -d "$DEPLOY_DIR" ] && rm -rf "$DEPLOY_DIR"
        # Remove nginx config
        SUBDOMAIN_CONF_NAME=$(echo "$ARG" | cut -d. -f1)
        NGINX_CONF="../docker/nginx/sites-enabled/${SUBDOMAIN_CONF_NAME}.conf"
        [ -f "$NGINX_CONF" ] && rm -f "$NGINX_CONF"
        docker exec nginx-proxy nginx -s reload >/dev/null 2>&1 || log_warn "No se pudo recargar Nginx"
        # Re-sincronizar JSON
        ./sync-registry.sh
        log_info "App '$ARG' eliminada completamente."
        ;;
        
    sync)
        ./sync-registry.sh
        ;;
        
    *)
        log_info "Uso: $0 <comando> [subdomain]"
        log_info "Comandos:"
        log_info "  list                   # Lista todas las apps"
        log_info "  info <subdomain>       # Info detallada"
        log_info "  logs <subdomain>       # Logs en tiempo real"
        log_info "  start <subdomain>      # Arrancar app"
        log_info "  stop <subdomain>       # Parar app"
        log_info "  restart <subdomain>    # Reiniciar app"
        log_info "  delete <subdomain>     # Eliminar completamente"
        log_info "  sync                   # Re-sincronizar registro JSON"
        ;;
esac
