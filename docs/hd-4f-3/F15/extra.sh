set -eu
here="$(cd "$(dirname "$0")" && pwd)"
cp="$PROBE_OUT:$F05_OUT:$(echo "$F05_LIB"/*.jar | tr ' ' :)"
work=$(mktemp -d)
java -XX:TieredStopAtLevel=1 -cp "$cp" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect -jvm-target 11 -Xfriend-paths="$PROBE_OUT" -cp "$cp" -d "$work/more.jar" "$here/Extra.kt"
java -cp "$work/more.jar:$cp" fixture.ExtraKt "$work"
