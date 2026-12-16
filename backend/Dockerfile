# Una sola imagen para los tres procesos: el perfil (api, realtime o worker)
# lo pone Docker Compose con SPRING_PROFILES_ACTIVE.
# Diseño: distrialdana-docs, 10-devops/ci-cd.md#dockerfile-del-backend

FROM eclipse-temurin:25-jdk AS build
WORKDIR /build
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
RUN ./mvnw -B -q dependency:go-offline
COPY src/ src/
# Las pruebas ya corrieron en el pipeline antes de construir la imagen
RUN ./mvnw -B -q package -DskipTests -Djacoco.skip=true -Dspotbugs.skip=true \
 && java -Djarmode=tools -jar target/*.jar extract --layers --launcher --destination extracted

FROM eclipse-temurin:25-jre
# Parches de seguridad del sistema que la imagen base todavía no trae (Trivy falla con un HIGH que ya tiene arreglo).
# pebble, el gestor de servicios de Ubuntu, viene suelto (sin paquete), así que apt no lo actualiza; no lo usamos
RUN apt-get update && apt-get upgrade -y --no-install-recommends && rm -rf /var/lib/apt/lists/* \
 && rm -f /usr/bin/pebble
RUN useradd --system --uid 10001 app
USER app
WORKDIR /app
# Capas de Spring Boot: las dependencias casi no cambian, el código sí
COPY --from=build /build/extracted/dependencies/ ./
COPY --from=build /build/extracted/spring-boot-loader/ ./
COPY --from=build /build/extracted/snapshot-dependencies/ ./
COPY --from=build /build/extracted/application/ ./
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -Duser.timezone=UTC"
ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]
