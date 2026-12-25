FROM nginxinc/nginx-unprivileged:1.27-alpine

ENV NGINX_ENVSUBST_OUTPUT_DIR=/tmp/conf.d \
    NGINX_ENVSUBST_FILTER=^(AUTH|USER|GROUP|MEDIA|EXPENSE|CALL|REPORT|NOTIFICATION|EVENT)_UPSTREAM_HOST$

USER root

RUN rm -f /etc/nginx/conf.d/default.conf \
    && printf '#!/bin/sh\nif [ -z "${AUTH_UPSTREAM_HOST:-}" ]; then\n    export AUTH_UPSTREAM_HOST=circleup-auth\nfi\nif [ -z "${USER_UPSTREAM_HOST:-}" ]; then\n    export USER_UPSTREAM_HOST=circleup-user\nfi\nif [ -z "${GROUP_UPSTREAM_HOST:-}" ]; then\n    export GROUP_UPSTREAM_HOST=circleup-group\nfi\nif [ -z "${MEDIA_UPSTREAM_HOST:-}" ]; then\n    export MEDIA_UPSTREAM_HOST=circleup-media\nfi\nif [ -z "${EXPENSE_UPSTREAM_HOST:-}" ]; then\n    export EXPENSE_UPSTREAM_HOST=circleup-expense\nfi\nif [ -z "${CALL_UPSTREAM_HOST:-}" ]; then\n    export CALL_UPSTREAM_HOST=circleup-call\nfi\nif [ -z "${REPORT_UPSTREAM_HOST:-}" ]; then\n    export REPORT_UPSTREAM_HOST=circleup-report\nfi\nif [ -z "${NOTIFICATION_UPSTREAM_HOST:-}" ]; then\n    export NOTIFICATION_UPSTREAM_HOST=circleup-notification\nfi\nif [ -z "${EVENT_UPSTREAM_HOST:-}" ]; then\n    export EVENT_UPSTREAM_HOST=circleup-event\nfi\nmkdir -p /tmp/conf.d\n' > /docker-entrypoint.d/05-auth-upstream-default.envsh \
    && chmod 0755 /docker-entrypoint.d/05-auth-upstream-default.envsh

COPY --chown=101:101 nginx.conf /etc/nginx/nginx.conf
COPY --chown=101:101 conf.d/default.conf.template /etc/nginx/templates/default.conf.template

USER 101:101

EXPOSE 8080

HEALTHCHECK --interval=30s --timeout=5s --start-period=10s --retries=3 \
    CMD ["curl", "-fsS", "http://localhost:8080/health"]
