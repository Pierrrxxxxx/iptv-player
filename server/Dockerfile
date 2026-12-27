FROM gradle:8.9-jdk17 AS build
WORKDIR /src
COPY . .
RUN ./gradlew installDist --no-daemon

FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=build /src/build/install/iptv-server/ ./
ENV PORT=8080
EXPOSE 8080
CMD ["/app/bin/iptv-server"]
