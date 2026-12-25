#!/bin/bash
# drehen.sh E03 – übersetzt Studio und Regie und filmt eine Folge. Ordner der App: FILM_APP (sonst zwei Ebenen höher).
# Die Filme, die im Bild laufen, liegen in den Projekten nebenan (docs/videos); FILM_NACHBARN nennt ihren gemeinsamen Ordner.
set -e
export LC_ALL=C.UTF-8 TZ=Europe/Berlin
unset JAVA_TOOL_OPTIONS _JAVA_OPTIONS
E=$1; e=${E,,}
HIER=$(cd "$(dirname "$0")" && pwd); APP=${FILM_APP:-$(cd "$HIER/../.." && pwd)}
wert() { python3 -c "import json,sys; print(json.load(open(sys.argv[1],encoding='utf-8'))[sys.argv[2]])" "$HIER/reihe.json" "$1"; }
KLASSE=$(wert filmklasse); ABLAGE=$(wert ablage)
ZIEL=${FILM_ZIEL:-$HIER}/$e; KL=${FILM_KLASSEN:-/tmp/film-klassen}; HEIM=${FILM_HEIM:-/home/daniel}
cd "$APP"; mkdir -p "$KL" "$ZIEL"
# die Regie greift auf Zugänge der Prüfklassen zurück; javac holt sich davon, was es braucht
javac -encoding UTF-8 -nowarn -d "$KL" -sourcepath "src:test:$HIER/java" -cp "lib/*" "$HIER"/java/com/dan/mediadbstudio/film/*.java
# jede Folge beginnt mit leerer Ablage, damit sie sich wiederholen lässt
rm -rf "${ZIEL:?}/platten" "${ZIEL:?}/film" "${HEIM:?}/${ABLAGE:?}"; mkdir -p "$HEIM"/{Desktop,Dokumente,Bilder,Downloads}
java -Dsun.java2d.uiScale=2 -Xmx4g -Duser.home="$HEIM" -Dfilm.ziel="$ZIEL" -Dfilm.heim="$HEIM" -Dfilm.werkzeug="$HIER" -Dfilm.nachbarn="${FILM_NACHBARN:-$APP/..}" $FILM_JAVA --add-opens java.desktop/javax.swing.plaf.basic=ALL-UNNAMED -Dfile.encoding=UTF-8 -Dsun.jnu.encoding=UTF-8 -Dstdout.encoding=UTF-8 -Duser.language=de -Duser.country=DE -cp "lib/*:src:$KL" "$KLASSE$E"
rm -rf "${ZIEL:?}/film"
