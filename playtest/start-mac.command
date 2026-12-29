#!/bin/bash
cd "$(dirname "$0")" || exit 1
echo "Britannia 1066 - Local Playtest"
if ! command -v java >/dev/null 2>&1; then
    echo "Install Java 21: https://adoptium.net/temurin/releases/?version=21"
    exit 1
fi
if [ -x /usr/libexec/java_home ]; then
    JAVA_HOME_21=$(/usr/libexec/java_home -v 21 2>/dev/null) || JAVA_HOME_21=""
    if [ -n "$JAVA_HOME_21" ]; then
        "$JAVA_HOME_21/bin/java" -jar launcher.jar
        exit $?
    fi
fi
java -jar launcher.jar
