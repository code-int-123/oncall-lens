FROM maven:3.9.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY pom.xml .
COPY src ./src
RUN mvn -q -DskipTests package

FROM eclipse-temurin:21-jre
WORKDIR /app
RUN useradd --system --create-home --uid 10001 opsbridge
COPY --from=build /src/target/opsbridge-mcp.jar /app/opsbridge-mcp.jar
COPY demo /app/demo
COPY config /app/config
RUN mkdir -p /app/data && chown -R opsbridge:opsbridge /app
USER opsbridge
ENV OPSBRIDGE_DATA_DIR=/app/data
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/opsbridge-mcp.jar"]
CMD ["--transport", "http"]
