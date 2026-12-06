# Forge Command Line Interface (CLI)

Forge unterstützt mehrere Kommandozeilenmodi für verschiedene Aufgaben ohne GUI.

---

## Übersicht der CLI-Modi

| Modus | Beschreibung |
|-------|-------------|
| `sim` | Headless AI-Simulation von Spielen |
| `gui` | Startet das normale Forge-Fenster mit optional vorbelegter Deckauswahl |
| `replay` | Interaktives Replay einer Spiel-Log-Datei |
| `parse` | Validierung von Kartendefinitionen |

---

## 1. Simulation Mode (`sim`)

Führt AI-vs-AI Spiele ohne GUI aus. Nützlich für Deck-Testing, Turniere oder Performance-Analysen.

### Syntax

```bash
java -jar forge-gui-desktop-*-jar-with-dependencies.jar sim [OPTIONS]
```

### Optionen

| Option | Parameter | Beschreibung | Standard |
|--------|-----------|--------------|----------|
| `-d` | `<deck1> ... <deckX>` | Liste von Deck-Dateien (`.dck`) oder Meta-Deck-Namen | **Pflicht** |
| `-D` | `[path]` | Absoluter Pfad zum Deck-Verzeichnis (überschreibt `-d` Pfad) | - |
| `-n` | `[N]` | Anzahl der Spiele | `1` |
| `-m` | `[M]` | Best-of-M Matches (überschreibt `-n`) | `1` |
| `-f` | `[F]` | Spielformat | `constructed` |
| `-t` | `[T]` | Turniermodus (Bracket, RoundRobin, Swiss) | - |
| `-p` | `[P]` | Anzahl Spieler pro Partie (nur Turnier) | `2` |
| `-q` | - | Quiet Mode (nur Ergebnis, keine Debug-Ausgaben) | - |
| `-c` | `[S]` | Timeout in Sekunden (Draw bei Überschreitung) | `120` |
| `-r` | `[replay.json]` | Replay-Datei für deterministische Simulation | - |

### Unterstützte Formate (`-f`)

- `constructed` (Standard)
- `Commander`
- `Oathbreaker`
- `TinyLeaders`
- `Brawl`
- `MomirBasic`
- `Vanguard`
- `MoJhoSto`

### Beispiele

#### Basis: 3 Spiele zwischen zwei Decks
```bash
java -jar forge-gui-desktop-*.jar sim -d deck1 deck2 -n 3
```
Decks werden in `%APPDATA%\Forge\decks\constructed\` gesucht.

#### Commander: Einzelnes 3-Spieler-Spiel
```bash
java -jar forge-gui-desktop-*.jar sim -d DeckA DeckB DeckC -f Commander
```
Decks werden in `%APPDATA%\Forge\decks\commander\` gesucht.

#### Turnier: Swiss-System, Best-of-3, alle Decks aus Ordner
```bash
java -jar forge-gui-desktop-*.jar sim -D "C:\MyDecks\" -m 3 -t Swiss -p 3
```

#### Mit Quiet Mode (weniger Output)
```bash
java -jar forge-gui-desktop-*.jar sim -d aggro_red control_blue -n 10 -q
```

#### Mit explizitem Deck-Pfad und Dateinamen
```bash
java -jar forge-gui-desktop-*.jar sim -D "D:\Decks\" -d myDeck.dck opponent.dck -n 5
```

#### Deterministische Replay-Simulation
```bash
java -jar forge-gui-desktop-*.jar sim -d deck1 deck2 -r replay_log.json -n 1
```
Verwendet die Draw-Order aus der Replay-Datei für deterministische Wiederholung.

### Ausgabe

- Jedes Spiel endet mit Gewinner-Ansage
- Bei Turnieren: Zusammenfassung aller Ergebnisse
- Mit `-q`: Nur Endergebnis
- Ohne `-q`: Vollständige Spiel-Logs
- Replay-JSON wird automatisch gespeichert in:
  - Simulation: `sim_<Format>_<Datum>.json`
  - Normal: `replay_<Format>_<Datum>.json`

### Hinweise

- **Windows EXE**: Ausgabe nur in Forge-Log-Datei, nicht in Console
- **Performance**: Komplexe Boardstates können langsam werden
- **AI-Limitierungen**: Siehe [AI.md](AI.md) für Details
- **Deck-Namen mit Leerzeichen**: In Anführungszeichen setzen: `"My Deck"`

---

## 2. Replay Mode (`replay`)

Startet Forge im GUI-Modus und lädt ein gespeichertes Spiel zur interaktiven Wiederholung.

### Syntax

```bash
java -jar forge-gui-desktop-*-jar-with-dependencies.jar replay <replay_log.json>
```

### Parameter

| Parameter | Beschreibung |
|-----------|--------------|
| `<replay_log.json>` | Pfad zur Replay-JSON-Datei |

### Beispiele

#### Mit absolutem Pfad
```powershell
java -jar forge-gui-desktop-*.jar replay "C:\Users\Name\AppData\Roaming\Forge\games\gamelogs\replay_Commander_2026-03-29_07-05-10.json"
```

#### Mit relativem Pfad
```bash
java -jar forge-gui-desktop-*.jar replay path/to/replay.json
```

### Ablauf

1. Forge startet normal (Splash-Screen, UI-Laden)
2. Home-Screen wird geladen
3. Spiel startet automatisch mit Replay-Daten:
   - Decks werden rekonstruiert
   - Bibliotheksreihenfolge wird wiederhergestellt
   - Mulligan-Entscheidungen werden übernommen

### Hinweise

- **Bibliotheksreihenfolge**: Wird exakt wiederhergestellt (sofern kein Shuffle)
- **`replayed_at` Feld**: Bestätigungsdialog bei erneutem Replay
- **Fehlerbehandlung**: Dialog bei ungültiger/fehlender Datei

**Details:** Siehe [CLI-REPLAY.md](CLI-REPLAY.md)

---

## 3. GUI Mode (`gui`)

Startet Forge im normalen GUI-Modus und kann optional die Deckauswahl in der Lobby vorausfüllen.

### Syntax

```powershell
java -jar forge-gui-desktop-*-jar-with-dependencies.jar gui [OPTIONS]
```

Alternativ ohne explizites `gui`:

```powershell
java -jar forge-gui-desktop-*-jar-with-dependencies.jar --deck "Mein Deck"
```

### Optionen

| Option | Parameter | Beschreibung | Standard |
|--------|-----------|--------------|----------|
| `--deck` / `--deck1` | `<Deckname>` | Setzt Lobby-Deck für Spieler 1 | - |
| `--deck2` | `<Deckname>` | Setzt Lobby-Deck für Spieler 2 | - |
| `--deck3` … `--deck8` | `<Deckname>` | Sets the lobby deck for players 3–8. The lobby opens with as many seats as the highest `--deckN` given; the extra seats are AI players (e.g. MaMo's playtest against a whole Legacy Game table) | - |
| `--name` / `--name1` … `--name8` | `<Spielername>` | Sets the player name of seat 1–8 (e.g. the Legacy Game player whose deck sits there). Seat 1 is the human player, whose name Forge keeps as its player name | - |
| `--format` | `commander\|oathbreaker\|tinyleaders\|brawl\|constructed` | Wählt Deck-State/Variante für die Vorauswahl | `commander` |
| `--guarantee-cards-under-test` | - | Hakt für Spieler 1 „Guarantee Cards Under Test in first 10 drawn cards" vor (nur wenn das Deck `CardsUnderTest=` enthält; einmalig, danach frei änderbar) | aus |

### Unknown cards: exit code 3

If a deck named with `--deck`/`--deckN` (or `sim -d`) holds a card that Forge's card database doesn't know (a typo, a non-English name, a card Forge doesn't have yet), Forge does not start. It prints one line per card to stderr and exits with code **3**. This happens after the card database loads, about 10 s after launch, and before any window opens:

```
Unknown card in deck "killriam - Elves Rematch (2026-02-15)": "Notacard Xyz"
```

Before this change, such a card was loaded as an unsupported placeholder that never entered the game, so the match quietly ran a card short. Names written as `Front // Back` for double-faced, adventure and battle cards now resolve by their front face, and lines starting with `//` are read as comments.

### Forge already open: the launch is handed over

An open Forge window takes later `gui ...` launches over instead of a second Forge opening. It listens on a loopback port and notes the port and a random token in `forge-gui-instance.txt` in the user's temp folder. A later launch sends its arguments there, and the open Forge then:

1. reloads the deck folders from disk, so a deck written just before (a MaMo rematch) is found,
2. checks the decks as a fresh launch does (unknown card → exit 3, deck not found → exit 2),
3. asks the player once before leaving a game in progress ("Leave match" / "Keep playing"); a left game counts as a loss,
4. sets up the Constructed lobby with the given format, seats, decks and names, and presses Start once every seat holds its deck.

The launching process exits as soon as the open Forge answers:

| Exit | stdout / stderr | Meaning |
|------|-----------------|---------|
| 0 | `Forge handoff: the running Forge took over this launch` (both) | the open Forge starts the match |
| 0 | `Forge handoff: brought the open Forge to the front` (both) | a launch without `--deck`: the open Forge only comes to the front |
| 2 | `Deck not found: "<name>"` | no deck with that `Name=` in the format's folder |
| 3 | `Unknown card in deck "<deck>": "<card>"` | as for a fresh launch |
| 4 | `The player kept the current match open in Forge` (or another reason) | the player chose "Keep playing", or Forge is in an online game |

A file left behind by a Forge that crashed points at a port nobody listens on; the launch then starts Forge normally.

### Beispiele

```powershell
java -jar forge-gui-desktop-*.jar gui --format commander --deck "Atraxa Poison" --deck2 "Mono Red"
java -jar forge-gui-desktop-*.jar gui --format commander --deck "Atraxa Poison" --deck2 "Mono Red" --deck3 "Elves" --deck4 "Spellslinger"
java -jar forge-gui-desktop-*.jar gui --format commander --deck "Atraxa Poison" --name1 "Alice" --deck2 "Mono Red" --name2 "Bob"
java -jar forge-gui-desktop-*.jar --deck "My Control Deck"
```

### Hinweise

- Diese Optionen schreiben die gewählte Lobby-Deckauswahl in die Forge-Preferences.
- Decknamen müssen so geschrieben sein wie sie in der Deckliste erscheinen.

---

## 4. Parse Mode (`parse`)

Validiert Kartendefinitionen aus `res/cardsfolder/`.

### Syntax

```bash
java -jar forge-gui-desktop-*-jar-with-dependencies.jar parse
```

### Funktion

- Lädt alle Karten-Scripts aus `res/cardsfolder/`
- Validiert Syntax und Referenzen
- Gibt Fehler/Warnungen aus

### Ausgabe

- Liste aller Parser-Fehler
- Ungültige Ability-Referenzen
- Fehlende Oracle-Texte

**Hinweis:** Nützlich bei Entwicklung neuer Kartenskripte.

---

## Allgemeine Hinweise

### Pfade zu Ressourcen

| Ressource | Windows | Linux/macOS |
|-----------|---------|-------------|
| Decks | `%APPDATA%\Forge\decks\` | `~/.forge/decks/` |
| Replays | `%APPDATA%\Forge\games\gamelogs\` | `~/.forge/games/gamelogs/` |
| Logs | `%APPDATA%\Forge\` | `~/.forge/` |

### JAR-Datei finden

Nach `mvn clean package -pl forge-gui-desktop -am`:

```bash
# Windows
forge-gui-desktop\target\forge-gui-desktop-*-jar-with-dependencies.jar

# Linux/macOS
forge-gui-desktop/target/forge-gui-desktop-*-jar-with-dependencies.jar
```

### Debugging

Für detaillierte Logs ohne GUI:

```bash
java -jar forge-gui-desktop-*.jar sim -d deck1 deck2 -n 1 2>&1 | tee simulation.log
```

### Performance-Tipps

- **Große Turniere**: `-q` Mode verwenden
- **Timeout setzen**: `-c 300` für komplexe Decks
- **Parallele Runs**: Mehrere Forge-Instanzen mit unterschiedlichen Decks

---

## Siehe auch

- [AI.md](AI.md) - Details zur AI-Implementierung
- [CLI-REPLAY.md](CLI-REPLAY.md) - Replay-System Details
- [AGENTS.md](../AGENTS.md) - Architektur-Dokumentation
- [FEATURE_GAME_REPLAY.md](FEATURE_GAME_REPLAY.md) - Replay-Format-Spezifikation

---

**Letzte Aktualisierung:** 2026-05-18
