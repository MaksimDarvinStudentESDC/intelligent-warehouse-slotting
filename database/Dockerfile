FROM postgres:17-alpine@sha256:69bacad2d537e24ac7f3e54cf875c3f0c2e8a985a40db3f63d27ab777748cd67
COPY --chmod=755 init/01-init-roles.sh /docker-entrypoint-initdb.d/

# The upstream entrypoint prepares PGDATA and drops privileges to postgres before startup.
