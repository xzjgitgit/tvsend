#!/usr/bin/env sh
# Gradle Wrapper 启动脚本（适用于 Windows Git Bash / macOS / Linux）
set -e
APP_HOME=$(cd "$(dirname "$0")" && pwd)
if command -v cygpath >/dev/null 2>&1; then
  APP_HOME=$(cygpath -w "$APP_HOME")
fi
CLASSPATH="$APP_HOME/gradle/wrapper/gradle-wrapper.jar"
if [ -n "$JAVA_HOME" ]; then
  JAVACMD="$JAVA_HOME/bin/java"
else
  JAVACMD=java
fi
exec "$JAVACMD" -classpath "$CLASSPATH" org.gradle.wrapper.GradleWrapperMain "$@"
