#!/bin/bash

CONF_DIR="../docker/nginx/sites-enabled"
OUTPUT="deployed-apps.json"

echo "[" > "$OUTPUT"
FIRST=true

for CONF in "$CONF_DIR"/*.conf; do
  [ -f "$CONF" ] || continue

  # Extraer subdomain desde server_name (app1.localhost → app1)
  SUBDOMAIN=$(grep -E "server_name" "$CONF" \
    | head -n1 \
    | awk '{print $2}' \
    | sed 's/;//' \
    | cut -d. -f1)

  # Extraer container_name desde proxy_pass (http://demoapp-1:8080)
  CONTAINER=$(grep -E "proxy_pass http" "$CONF" \
    | head -n1 \
    | sed -E 's/.*http:\/\/([^:]+).*/\1/')

  # Verificar si el contenedor existe
  if ! docker inspect "$CONTAINER" >/dev/null 2>&1; then
    STATUS="not_found"
    GIT_URL=""
    BRANCH=""
    JAVA_VERSION=""
    DEPLOYED_AT=""
  else
    GIT_URL=$(docker inspect -f '{{ index .Config.Labels "app.git_url" }}' "$CONTAINER")
    BRANCH=$(docker inspect -f '{{ index .Config.Labels "app.branch" }}' "$CONTAINER")
    STATUS=$(docker inspect -f '{{.State.Status}}' "$CONTAINER")
	JAVA_VERSION=$(docker inspect -f '{{ index .Config.Labels "app.java_version" }}' "$CONTAINER")
    DEPLOYED_AT=$(docker inspect -f '{{ index .Config.Labels "app.deployed_at" }}' "$CONTAINER")
  fi

  # Manejo de comas JSON
  if [ "$FIRST" = true ]; then
    FIRST=false
  else
    echo "," >> "$OUTPUT"
  fi

  cat >> "$OUTPUT" <<EOF
  {
    "subdomain": "$SUBDOMAIN",
    "container_name": "$CONTAINER",
    "git_url": "$GIT_URL",
    "branch": "$BRANCH",
    "status": "$STATUS",
    "deployed_at": "$DEPLOYED_AT",
    "java_version": "$JAVA_VERSION"
  }
EOF

done

echo "]" >> "$OUTPUT"

echo "✔ deployed-apps.json generado correctamente"
