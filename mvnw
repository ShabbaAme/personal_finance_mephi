#!/bin/sh
# Локальный Maven: загрузка только официального архива с закреплённой SHA-512.
set -eu
BASE_DIR=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
VERSION=3.9.9
MAVEN_HOME="$BASE_DIR/.mvn/apache-maven-$VERSION"
SHA512=a555254d6b53d267965a3404ecb14e53c3827c09c3b94b5678835887ab404556bfaf78dcfe03ba76fa2508649dca8531c74bca4d5846513522404d48e8c4ac8b
if [ ! -x "$MAVEN_HOME/bin/mvn" ]; then
  umask 077
  mkdir -p "$BASE_DIR/.mvn"
  WORK=$(mktemp -d "$BASE_DIR/.mvn/.maven-bootstrap.XXXXXX")
  trap 'rm -rf "$WORK"' EXIT HUP INT TERM
  ARCHIVE="$WORK/maven.tar.gz"
  URL="https://repo.maven.apache.org/maven2/org/apache/maven/apache-maven/$VERSION/apache-maven-$VERSION-bin.tar.gz"
  if command -v curl >/dev/null 2>&1; then
    curl --fail --location --silent --show-error --proto '=https' --tlsv1.2 "$URL" -o "$ARCHIVE"
  elif command -v wget >/dev/null 2>&1; then
    wget -q -O "$ARCHIVE" "$URL"
  else
    echo 'Нужен curl или wget для загрузки Maven.' >&2
    exit 1
  fi
  if command -v sha512sum >/dev/null 2>&1; then
    ACTUAL=$(sha512sum "$ARCHIVE" | awk '{print $1}')
  elif command -v shasum >/dev/null 2>&1; then
    ACTUAL=$(shasum -a 512 "$ARCHIVE" | awk '{print $1}')
  else
    echo 'Нужен sha512sum или shasum для проверки Maven.' >&2
    exit 1
  fi
  if [ "$ACTUAL" != "$SHA512" ]; then
    echo 'Ошибка SHA-512: архив Maven не прошёл проверку.' >&2
    exit 1
  fi
  tar -xzf "$ARCHIVE" -C "$WORK"
  # Параллельная сборка могла уже установить тот же проверенный Maven.
  if [ ! -x "$MAVEN_HOME/bin/mvn" ]; then
    mv "$WORK/apache-maven-$VERSION" "$MAVEN_HOME"
  fi
  rm -rf "$WORK"
  trap - EXIT HUP INT TERM
fi
exec "$MAVEN_HOME/bin/mvn" "$@"
