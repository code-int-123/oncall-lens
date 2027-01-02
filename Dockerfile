FROM maven:3.9.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY pom.xml .
COPY connector-api ./connector-api
COPY src ./src
RUN mvn -q -f connector-api/pom.xml install -DskipTests && mvn -q -DskipTests -Pdocker package

FROM eclipse-temurin:21-jre
# The MCP Registry checks that this matches the name in server.json.
LABEL io.modelcontextprotocol.server.name="io.github.code-int-123/oncall-lens"
WORKDIR /app
RUN useradd --system --create-home --uid 10001 oncalllens
COPY --from=build /src/target/oncall-lens.jar /app/oncall-lens.jar
COPY demo /app/demo
COPY config /app/config
RUN mkdir -p /app/data && chown -R oncalllens:oncalllens /app
USER oncalllens
ENV ONCALL_LENS_DATA_DIR=/app/data
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/oncall-lens.jar"]
CMD ["--transport", "http"]
