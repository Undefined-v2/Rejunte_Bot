# Etapa 1: compilar el jar con el Maven Wrapper
FROM eclipse-temurin:21-jdk AS build
WORKDIR /app
# Primero solo lo que define las dependencias, para que Docker las deje en caché
COPY mvnw pom.xml ./
COPY .mvn .mvn
RUN chmod +x mvnw && ./mvnw -B -ntp dependency:go-offline
COPY src src
# Los tests corren en el CI
RUN ./mvnw -B -ntp package -DskipTests

# Etapa 2: solo el JRE y el jar
FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
RUN adduser -S -D -H rejunte
COPY --from=build /app/target/rejunte-bot-*.jar app.jar
USER rejunte
# Los archivos se pasan a base64 en memoria: por defecto la JVM usa solo el 25% de la RAM
ENV JAVA_OPTS="-XX:MaxRAMPercentage=75"
EXPOSE 8080
# exec: java queda como proceso principal y recibe la señal de apagado
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar app.jar"]
