FROM eclipse-temurin:17-jre-noble
RUN apt-get update && apt-get install -y --no-install-recommends \
    tesseract-ocr libtesseract-dev libleptonica-dev libgomp1 libfontconfig1 fonts-dejavu-core \
    && rm -rf /var/lib/apt/lists/*
WORKDIR /app
COPY tessdata/ /app/tessdata/
COPY offer-server/target/offer-server-1.0-SNAPSHOT.jar /app/app.jar
EXPOSE 9999
ENTRYPOINT ["java", "-Djava.awt.headless=true", "-jar", "/app/app.jar"]
