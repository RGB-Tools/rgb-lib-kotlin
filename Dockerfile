FROM debian:trixie-slim

# same paths as the official rust image
ENV RUSTUP_HOME="/usr/local/rustup" CARGO_HOME="/usr/local/cargo"
ENV PATH="$CARGO_HOME/bin:$PATH"

RUN mkdir -p /usr/share/man/man1 \
    && apt-get update \
    && apt-get install -y --no-install-recommends \
        adduser ca-certificates cmake g++ git gosu libpcre2-dev libssl-dev make \
        openjdk-21-jdk pkg-config unzip wget \
    && apt-get clean && rm -rf /var/lib/apt/lists/* /tmp/* /var/tmp/*

ARG USER="rgb-lib-kotlin"
ENV USER="$USER" USER_HOME="/home/$USER"
RUN adduser --home "$USER_HOME" --disabled-login --gecos "$USER user" $USER

ARG NDK_VERSION="25.2.9519653"
ENV ANDROID_SDK_ROOT="$USER_HOME/sdk"
ENV ANDROID_NDK_ROOT="$ANDROID_SDK_ROOT/ndk/$NDK_VERSION"

USER "$USER"

RUN cd && mkdir android-cli && cd android-cli \
    && wget https://dl.google.com/android/repository/commandlinetools-linux-14742923_latest.zip \
    && unzip commandlinetools-linux-*_latest.zip \
    && mkdir $ANDROID_SDK_ROOT \
    && mv cmdline-tools $ANDROID_SDK_ROOT/ \
    && cd && rm -rf android-cli

RUN yes | $ANDROID_SDK_ROOT/cmdline-tools/bin/sdkmanager --sdk_root=$ANDROID_SDK_ROOT \
        "platform-tools" \
        "build-tools;36.0.0" \
        "platforms;android-36" \
        "ndk;$NDK_VERSION" \
        "cmake;3.22.1"

WORKDIR $USER_HOME/rgb-lib-kotlin

# install the toolchain defined in rust-toolchain.toml, with no other one
USER root
COPY rust-toolchain.toml .
RUN wget -qO- https://sh.rustup.rs \
        | sh -s -- -y --no-modify-path --profile minimal --default-toolchain none \
    && rustup toolchain install \
    && chmod -R a+w "$RUSTUP_HOME" "$CARGO_HOME"
USER "$USER"

COPY . .

RUN ./gradlew -v

USER root

COPY entrypoint.sh /usr/local/bin/
RUN chmod +x /usr/local/bin/entrypoint.sh

ENTRYPOINT ["/usr/local/bin/entrypoint.sh"]
