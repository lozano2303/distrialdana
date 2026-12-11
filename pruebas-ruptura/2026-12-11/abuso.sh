#!/bin/sh
# Entradas abusivas (fase 3). Corre dentro de la red del proyecto aislado:
#   MSYS_NO_PATHCONV=1 docker run --rm --network distrialdana-loadtest_default \
#     -v "C:/dev-kriztoff/distrialdana/pruebas-ruptura/2026-12-11:/work" --entrypoint sh curlimages/curl:8.23.0 /work/abuso.sh
# Esperado: 4xx limpio, sin stack trace, sin duplicados, sin cuelgues.
B=http://api:8080/api/v1
XRW='X-Requested-With: XMLHttpRequest'
JS='Content-Type: application/json'
t() { # nombre, luego args de curl
  n=$1; shift
  r=$(curl -s -m 30 -o /tmp/body -w '%{http_code} %{time_total}s' "$@")
  echo "[$n] -> $r | $(head -c 220 /tmp/body | tr '\n' ' ')"
}
BIG=$(head -c 1048576 /dev/zero | tr '\0' 'a')
echo "$BIG" > /tmp/big
printf '{"email":"a@example.com","password":"%s"}' "$BIG" > /tmp/bigjson
DOCS=$(curl -s $B/security/legal-documents/current | grep -o '"legalDocumentId":[0-9]*' | grep -o '[0-9]*' | tr '\n' ',' | sed 's/,$//')
echo "documentos vigentes: [$DOCS]"

printf '{"refreshToken":"%s"}' "$(head -c 200000 /tmp/big)" > /tmp/bigrefresh
printf '{"email":"a@example.com","password":"una-clave-larga-123","firstName":"%s","lastName":"b","acceptedDocumentIds":[%s]}' "$BIG" "$DOCS" > /tmp/bigreg
echo "== login =="
t login-json-roto -X POST $B/security/auth/login -H "$JS" -H "$XRW" -d '{"email": "x@y.com", "password":'
t login-sin-campos -X POST $B/security/auth/login -H "$JS" -H "$XRW" -d '{}'
t login-tipos-malos -X POST $B/security/auth/login -H "$JS" -H "$XRW" -d '{"email":123,"password":["a"]}'
t login-clave-1MB -X POST $B/security/auth/login -H "$JS" -H "$XRW" --data-binary @/tmp/bigjson
t login-sin-XRW -X POST $B/security/auth/login -H "$JS" -d '{"email":"a@example.com","password":"x"}'
t login-content-type-texto -X POST $B/security/auth/login -H 'Content-Type: text/plain' -H "$XRW" -d 'hola'
t login-null -X POST $B/security/auth/login -H "$JS" -H "$XRW" -d 'null'
t login-anidado-profundo -X POST $B/security/auth/login -H "$JS" -H "$XRW" -d "$(i=0; s=''; while [ $i -lt 3000 ]; do s="$s["; i=$((i+1)); done; echo "$s")"
echo "== refresh =="
t refresh-sin-cookie -X POST $B/security/auth/refresh -H "$XRW"
t refresh-token-basura -X POST $B/security/auth/refresh -H "$JS" -H "$XRW" -H 'X-Client-Type: field-app' -d '{"refreshToken":"basura"}'
t refresh-token-1MB -X POST $B/security/auth/refresh -H "$JS" -H "$XRW" -H 'X-Client-Type: field-app' --data-binary @/tmp/bigrefresh
echo "== JWT =="
t jwt-basura -H 'Authorization: Bearer abc.def.ghi' $B/security/me
t jwt-alg-none -H 'Authorization: Bearer eyJhbGciOiJub25lIn0.eyJzdWIiOiIxIn0.' $B/security/me
echo "== catalogo =="
t products-size-100000 "$B/catalog/products?size=100000"
t products-size-negativo "$B/catalog/products?size=-1"
t products-page-enorme "$B/catalog/products?page=2147483647&size=100"
t products-page-overflow "$B/catalog/products?page=99999999999"
t products-size-texto "$B/catalog/products?size=abc"
t products-q-1MB-aprox "$B/catalog/products?q=$(head -c 6000 /tmp/big)"
t products-q-comodines "$B/catalog/products?q=%25%25%25_%5C"
t products-q-sqli "$B/catalog/products?q=%27%20OR%201%3D1--"
t products-sort-raro "$B/catalog/products?sort=password,desc"
t products-lineId-texto "$B/catalog/products?lineId=abc"
t products-includeInactive-anonimo "$B/catalog/products?includeInactive=true"
t product-uuid-malo "$B/catalog/products/no-es-uuid"
t product-uuid-inexistente "$B/catalog/products/00000000-0000-0000-0000-000000000000"
t product-page-slug-inexistente "$B/catalog/product-pages/no-existe-xyz"
t product-page-slug-traversal "$B/catalog/product-pages/..%2F..%2Fetc%2Fpasswd"
t availability-uuid-malo "$B/catalog/presentations/xyz/availability"
t offline-anonimo "$B/catalog/offline/changes"
t ruta-inexistente "$B/no/existe"
t metodo-no-permitido -X DELETE "$B/catalog/lines"
echo "== registro =="
REG() { printf '{"email":"%s","password":"una-clave-larga-123","firstName":"Prueba","lastName":"Ruptura","acceptedDocumentIds":[%s]}' "$1" "$DOCS"; }
t register-json-roto -X POST $B/security/auth/register -H "$JS" -H "$XRW" -d '{"email":'
t register-sin-docs -X POST $B/security/auth/register -H "$JS" -H "$XRW" -d '{"email":"a@example.com","password":"una-clave-larga-123","firstName":"a","lastName":"b","acceptedDocumentIds":[]}'
t register-docs-inexistentes -X POST $B/security/auth/register -H "$JS" -H "$XRW" -d '{"email":"a@example.com","password":"una-clave-larga-123","firstName":"a","lastName":"b","acceptedDocumentIds":[999999]}'
t register-docs-negativos -X POST $B/security/auth/register -H "$JS" -H "$XRW" -d '{"email":"a@example.com","password":"una-clave-larga-123","firstName":"a","lastName":"b","acceptedDocumentIds":[-1, 9223372036854775807]}'
t register-docs-overflow -X POST $B/security/auth/register -H "$JS" -H "$XRW" -d '{"email":"a@example.com","password":"una-clave-larga-123","firstName":"a","lastName":"b","acceptedDocumentIds":[99999999999999999999]}'
t register-nombre-1MB -X POST $B/security/auth/register -H "$JS" -H "$XRW" --data-binary @/tmp/bigreg
t register-valido-1 -X POST $B/security/auth/register -H "$JS" -H "$XRW" -d "$(REG ruptura-uno@example.com)"
echo "== registro: 20 en paralelo con el MISMO correo =="
i=0; while [ $i -lt 20 ]; do
  curl -s -m 60 -o /dev/null -w "%{http_code}\n" -X POST $B/security/auth/register -H "$JS" -H "$XRW" -d "$(REG carrera-doble@example.com)" >> /tmp/carrera &
  i=$((i+1)); done; wait
sort /tmp/carrera | uniq -c
echo "fin"
