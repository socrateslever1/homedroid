# Isolated qualification; never shipped as an Android package.
FROM alpine:3.24
RUN apk add --no-cache bash git curl ca-certificates python3 libstdc++ libgcc coreutils tar xz util-linux
COPY upstream.json install-alpine-candidate.sh offline-probe.py /qualification/
ENV HOME=/opt/hermes-qualification/home HERMES_HOME=/opt/hermes-qualification/state
ENV PATH=/opt/hermes-qualification/home/.local/bin:$PATH
RUN sh /qualification/install-alpine-candidate.sh
CMD ["python3", "/qualification/offline-probe.py"]
