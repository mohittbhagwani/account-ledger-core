# Multi-stage build for a batch application: it replays the six-day event stream,
# prints the report, and exits. There is no server to keep alive, no port to
# expose and no volume to mount, because there is nothing to persist -- the
# ledger lives in the JVM heap for the lifetime of one replay.
#
# The container is packaging, not architecture. Nothing here adds a database, a
# web layer or a persistence unit; see README.md for why that is deliberate.

# ---------- build ----------
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /build

# Dependencies first, in their own layer, so a source-only change does not
# re-resolve the whole tree on every rebuild.
COPY pom.xml .
RUN mvn -B -q dependency:go-offline

COPY src ./src

# The green suite runs as part of the image build, so an image cannot be produced
# from a broken ledger. KnownFailureTest is excluded from `mvn test` by design and
# is run separately by ./run-tests.sh -- see README.md.
RUN mvn -B -q package

# ---------- runtime ----------
FROM eclipse-temurin:21-jre-alpine AS runtime
WORKDIR /app

# Unprivileged: the process reads nothing and writes nothing, so it has no
# business running as root.
RUN addgroup -S ledger && adduser -S -G ledger ledger

COPY --from=build /build/target/account-ledger-core-*.jar /app/ledger.jar
USER ledger

ENTRYPOINT ["java", "-jar", "/app/ledger.jar"]
