FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY pom.xml .
RUN mvn -B -q dependency:go-offline
COPY src src
RUN mvn -B -q package -DskipTests && cp target/buckingham-mcp-*.jar /buckingham-mcp.jar

FROM eclipse-temurin:21-jre
RUN useradd --system --no-create-home mcp
COPY --from=build /buckingham-mcp.jar /opt/buckingham-mcp.jar
USER mcp
# MCP over stdio: run with "docker run -i --rm <image>"; any arguments select the command line mode (check, groups, convert, ...)
ENTRYPOINT ["java", "-XX:+UseSerialGC", "-XX:TieredStopAtLevel=1", "-jar", "/opt/buckingham-mcp.jar"]
