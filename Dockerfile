# Etapa de build
FROM gradle:8.7-jdk21 AS build
WORKDIR /app

COPY gradlew gradlew
COPY gradle gradle
COPY build.gradle.kts settings.gradle.kts ./
RUN chmod +x gradlew

COPY . .
RUN ./gradlew kotlinUpgradeYarnLock --no-daemon
RUN ./gradlew :composeApp:jsBrowserProductionWebpack --no-daemon
RUN test -s composeApp/build/kotlin-webpack/js/productionExecutable/composeApp.js

# Etapa de runtime (Nginx para servir os arquivos estáticos)
FROM nginx:1.27-alpine
COPY nginx.conf /etc/nginx/conf.d/default.conf
RUN nginx -t
COPY docker/40-runtime-config.sh /docker-entrypoint.d/40-runtime-config.sh
RUN chmod +x /docker-entrypoint.d/40-runtime-config.sh
WORKDIR /usr/share/nginx/html
COPY --from=build /app/composeApp/build/kotlin-webpack/js/productionExecutable/ ./
COPY --from=build /app/composeApp/src/webMain/resources/index.html ./index.html
COPY --from=build /app/composeApp/src/webMain/resources/styles.css ./styles.css
EXPOSE 80
