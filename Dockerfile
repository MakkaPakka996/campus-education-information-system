FROM eclipse-temurin:21-jre-jammy
WORKDIR /app
COPY --chown=10001:10001 backend/target/campus-backend-1.0.0.jar app.jar
USER 10001:10001
EXPOSE 8085
ENTRYPOINT ["java","-jar","/app/app.jar"]
