# Zero third-party dependencies => nothing to drift. JDK pinned to an exact version.
FROM eclipse-temurin:21.0.5_11-jdk
WORKDIR /app
COPY Makefile ./
COPY src ./src
RUN apt-get update -qq && apt-get install -y -qq --no-install-recommends make && rm -rf /var/lib/apt/lists/* \
 && make build
CMD ["make", "run"]
