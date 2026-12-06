/*
 * Forge: Play Magic: the Gathering.
 * Copyright (C) 2011  Forge Team
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */
package forge.view;

import forge.GuiDesktop;
import forge.Singletons;
import forge.deck.Deck;
import forge.deckchooser.FDeckChooser;
import forge.error.ExceptionHandler;
import forge.game.GameType;
import forge.gamemodes.match.GameLobby;
import forge.gamemodes.match.LobbySlot;
import forge.gui.GuiBase;
import forge.gui.card.CardReaderExperiments;
import forge.gui.framework.EDocID;
import forge.gui.framework.FScreen;
import forge.localinstance.properties.ForgePreferences;
import forge.localinstance.properties.ForgePreferences.FPref;
import forge.model.CardCollections;
import forge.model.FModel;
import forge.screens.home.CHomeUI;
import forge.screens.home.VLobby;
import forge.screens.home.replay.CSubmenuReplay;
import forge.screens.home.sanctioned.VSubmenuConstructed;
import forge.screens.match.CMatchUI;
import forge.screens.match.VMatchUI;
import forge.toolbox.FOptionPane;
import forge.util.BuildInfo;
import forge.util.storage.IStorage;
import io.sentry.Sentry;

import javax.swing.SwingUtilities;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Main class for Forge's swing application view.
 */
public final class Main {
    /** Seats --deck1 .. --deck8 can fill; matches the lobby's MAX_PLAYERS and the per-seat deck prefs. */
    private static final int MAX_CLI_SEATS = 8;

    /**
     * System property holding how many lobby seats the CLI asked for (the highest --deckN given), read by the
     * Constructed lobby when it is built. A plain property, like guaranteeCardsUnderTestP1, so it is never saved.
     */
    public static final String CLI_PLAYER_COUNT_PROPERTY = "forge.cliPlayerCount";

    /**
     * Prefix of the system properties holding a seat's player name from --name/--name1 .. --name8 (0-based seat
     * appended, e.g. "forge.cliSeatName.2"), read by the Constructed lobby. MaMo names each seat after the Legacy
     * Game player whose deck sits there. Never saved as a preference by the CLI itself.
     */
    public static final String CLI_SEAT_NAME_PROPERTY_PREFIX = "forge.cliSeatName.";

    private static final class GuiLaunchOptions {
        /** Deck name per lobby seat from --deck/--deck1 .. --deck8; null where none was given. */
        private final String[] seatDecks = new String[MAX_CLI_SEATS];
        /** Player name per lobby seat from --name/--name1 .. --name8; null where none was given. */
        private final String[] seatNames = new String[MAX_CLI_SEATS];
        private GuiDeckFormat format = GuiDeckFormat.COMMANDER;
        private String pendingReplayPath;
        private boolean pendingReplayShuffle = false;
        private boolean guaranteeCardsUnderTest = false;
    }

    /**
     * Stores all format metadata as plain strings to avoid triggering
     * DeckType / GameType static initializers (which need Localizer)
     * before the GUI has set it up.
     */
    private enum GuiDeckFormat {
        COMMANDER("commander", "COMMANDER_DECK", FPref.COMMANDER_DECK_STATES, "Commander"),
        OATHBREAKER("oathbreaker", "OATHBREAKER_DECK", FPref.OATHBREAKER_DECK_STATES, "Oathbreaker"),
        TINYLEADERS("tinyleaders", "TINY_LEADERS_DECK", FPref.TINY_LEADER_DECK_STATES, "TinyLeaders"),
        BRAWL("brawl", "BRAWL_DECK", FPref.BRAWL_DECK_STATES, "Brawl"),
        CONSTRUCTED("constructed", "CUSTOM_DECK", FPref.CONSTRUCTED_DECK_STATES, null);

        private final String cliName;
        private final String deckTypeName;
        private final FPref[] prefKeys;
        /** GameType enum constant name, resolved lazily after Localizer is ready. */
        private final String variantName;

        GuiDeckFormat(final String cliName, final String deckTypeName, final FPref[] prefKeys, final String variantName) {
            this.cliName = cliName;
            this.deckTypeName = deckTypeName;
            this.prefKeys = prefKeys;
            this.variantName = variantName;
        }

        private static GuiDeckFormat fromCliValue(final String value) {
            final String normalized = value.trim().toLowerCase(Locale.ROOT).replace("_", "").replace("-", "");
            for (final GuiDeckFormat format : values()) {
                if (format.cliName.equals(normalized)) {
                    return format;
                }
            }
            return null;
        }
    }

    /**
     * Main entry point for Forge
     */
    public static void main(final String[] args) {
        // Command line modes must never touch the display: they run on servers, in CI, and over ssh.
        // This has to happen before any AWT class loads, so it also has to happen before Sentry.init.
        final String mode = args.length > 0 ? args[0].toLowerCase() : "";
        if (isCommandLineMode(mode) && System.getProperty("java.awt.headless") == null) {
            // Only when the user hasn't decided: setting this here would otherwise beat an explicit
            // -Djava.awt.headless=false on the command line, since it runs before GraphicsEnvironment
            // caches its answer.
            System.setProperty("java.awt.headless", "true");
        }

        // Sentry chains to whatever default handler is already installed, but if none is, an uncaught
        // exception is reported and then discarded without ever reaching stderr. Install a printing
        // handler first so failures during the startup below are visible rather than a bare exit code.
        //
        // This cannot just be registerErrorHandling() moved up: that reads ForgeConstants.LOG_FILE,
        // whose class initializer resolves ASSETS_DIR through GuiBase.getInterface() and so needs the
        // GUI interface already set. The window we need covered includes setting it, which is where
        // the headless crash this fix is about used to happen — so the real handler cannot be
        // installed early enough to see it, and something simpler has to cover the gap.
        //
        // Scope: registerErrorHandling() then replaces the default handler outright, so this one
        // covers only the window up to that call. After it, visibility depends on BugReporter, which
        // prints before it reports.
        Thread.setDefaultUncaughtExceptionHandler((t, ex) -> {
            System.err.println("Uncaught exception in thread " + t.getName() + ":");
            ex.printStackTrace();
            System.err.flush();
        });

        Sentry.init(options -> {
            options.setEnableExternalConfiguration(true);
            options.setRelease(BuildInfo.getVersionString());
            options.setEnvironment(System.getProperty("os.name"));
            options.setTag("Java Version", System.getProperty("java.version"));
            options.setShutdownTimeoutMillis(5000);
            // these belong to sentry.properties, but somehow some OS/Zip tool discards it?
            if (options.getDsn() == null || options.getDsn().isEmpty())
                options.setDsn("https://87bc8d329e49441895502737c069067b@sentry.asgardsrealm.net/3");
        }, true);

        // HACK - temporary solution to "Comparison method violates it's general contract!" crash
        //System.setProperty("java.util.Arrays.useLegacyMergeSort", "true");

        //Turn off the Java 2D system's use of Direct3D to improve rendering speed (particularly when Full Screen)
        System.setProperty("sun.java2d.d3d", "false");

        //Turn on OpenGl acceleration to improve performance
        //System.setProperty("sun.java2d.opengl", "True");

        //setup GUI interface
        GuiBase.setInterface(new GuiDesktop());

        //install our error handler
        ExceptionHandler.registerErrorHandling();
        GuiBase.logHWInfo();

        // Start splash screen first, then data models, then controller.
        if (args.length == 0) {
            startGui();
            return;
        }

        // command line startup here
        if ("gui".equals(mode) || mode.startsWith("--")) {
            final String[] guiArgs = "gui".equals(mode) ? Arrays.copyOfRange(args, 1, args.length) : args;
            try {
                final GuiLaunchOptions options = parseGuiLaunchOptions(guiArgs);
                // A Forge window already open takes this launch over (reloads decks, starts the match) and
                // this process exits; with none open, it carries on and becomes that window itself.
                InstanceHandoff.handOffIfRunning(guiArgs);
                startGui(options);
            } catch (IllegalArgumentException ex) {
                System.out.println(ex.getMessage());
                printGuiUsage();
                System.exit(1);
            }
            return;
        }

        switch (mode) {
            case "sim":
                SimulateMatch.simulate(args);
                break;

            case "parse":
                CardReaderExperiments.parseAllCards(args);
                break;

            case "server":
                System.out.println("Dedicated server mode.\nNot implemented.");
                break;

            case "replay":
                if (args.length < 2) {
                    System.out.println("Error: Missing replay file path.\nUsage: java -jar <jar> replay <path-to-replay.json> [--shuffle|-s]");
                    System.exit(1);
                }
                final GuiLaunchOptions replayOptions = new GuiLaunchOptions();
                replayOptions.pendingReplayPath = args[1];
                if (args.length > 2 && ("--shuffle".equalsIgnoreCase(args[2]) || "-s".equalsIgnoreCase(args[2]))) {
                    replayOptions.pendingReplayShuffle = true;
                }
                startGui(replayOptions);
                return; // GUI stays alive on its own non-daemon thread; skip the System.exit(0) below

            default:
                System.out.println("Unknown mode.\nKnown modes are 'sim', 'parse', 'server', 'gui', 'replay'.");
                break;
        }

        System.exit(0);
    }

    /**
     * Modes that run to completion on the console and never open a window, and so should force
     * headless AWT. Keep in sync with the named cases of the switch in {@link #main(String[])}.
     * The switch's {@code default} arm also stays on the console, but an unrecognised argument is
     * not a mode and only prints usage, so it is deliberately not listed here.
     */
    public static boolean isCommandLineMode(final String mode) {
        return "sim".equals(mode) || "parse".equals(mode) || "server".equals(mode);
    }

    private static void startGui() {
        startGui(null);
    }

    private static void startGui(final GuiLaunchOptions options) {
        Singletons.initializeOnce(true);

        // Apply CLI deck preselection after FModel/preferences are ready
        if (options != null) {
            // Before any window opens: a deck with a card Forge doesn't know must not start a game short a card.
            checkSeatDecksForUnknownCards(options);
            applyGuiLaunchOptions(options);
        }

        // Controller can now step in and take over.
        Singletons.getControl().initialize();

        // From now on a later `gui ...` launch hands its match to this window instead of opening a second Forge.
        InstanceHandoff.startListening();

        // Auto-launch a pending replay only now that the GUI, skins, and home screen
        // submenus (which reference skin icons in their constructors) have finished
        // initializing — referencing CSubmenuReplay any earlier than this crashes with
        // an NPE on an unloaded skin icon (e.g. IMG_BTN_START_OVER). Must run on the EDT: the
        // match screen's Swing components (e.g. PlayerDetailsPanel) assert this themselves
        // and throw IllegalStateException otherwise, same as every other caller of
        // startReplayFromPath, which are all invoked from Swing UI callbacks already on the EDT.
        if (options != null && options.pendingReplayPath != null) {
            final String replayPath = options.pendingReplayPath;
            final boolean shuffle = options.pendingReplayShuffle;
            SwingUtilities.invokeLater(() -> CSubmenuReplay.SINGLETON_INSTANCE.startReplayFromPath(replayPath, shuffle));
        }
    }

    private static GuiLaunchOptions parseGuiLaunchOptions(final String[] args) {
        final GuiLaunchOptions options = new GuiLaunchOptions();

        for (int i = 0; i < args.length; i++) {
            final String arg = args[i];
            final int seat = cliSeatIndex(arg);
            if (seat >= 0) {
                options.seatDecks[seat] = requireOptionValue(args, ++i, arg);
                continue;
            }
            final int nameSeat = cliNameSeatIndex(arg);
            if (nameSeat >= 0) {
                options.seatNames[nameSeat] = requireOptionValue(args, ++i, arg);
                continue;
            }
            switch (arg) {
                case "--guarantee-cards-under-test":
                    options.guaranteeCardsUnderTest = true;
                    break;
                case "--format":
                    final String formatValue = requireOptionValue(args, ++i, arg);
                    final GuiDeckFormat format = GuiDeckFormat.fromCliValue(formatValue);
                    if (format == null) {
                        throw new IllegalArgumentException("Unknown GUI format: " + formatValue);
                    }
                    options.format = format;
                    break;
                case "-h":
                case "--help":
                    printGuiUsage();
                    System.exit(0);
                    break;
                default:
                    throw new IllegalArgumentException("Unknown GUI option: " + arg);
            }
        }

        return options;
    }

    /** Lobby seat (0-based) a deck option fills: --deck and --deck1 are seat 0, --deck2 .. --deck8 seats 1-7; -1 otherwise. */
    public static int cliSeatIndex(final String option) {
        return seatIndex("--deck", option);
    }

    /** Lobby seat (0-based) a name option names: --name and --name1 are seat 0, --name2 .. --name8 seats 1-7; -1 otherwise. */
    public static int cliNameSeatIndex(final String option) {
        return seatIndex("--name", option);
    }

    private static int seatIndex(final String prefix, final String option) {
        if (prefix.equals(option)) {
            return 0;
        }
        if (option == null || option.length() != prefix.length() + 1 || !option.startsWith(prefix)) {
            return -1;
        }
        final int seat = option.charAt(option.length() - 1) - '1';
        return seat >= 0 && seat < MAX_CLI_SEATS ? seat : -1;
    }

    private static String requireOptionValue(final String[] args, final int valueIndex, final String option) {
        if (valueIndex >= args.length) {
            throw new IllegalArgumentException("Missing value for option: " + option);
        }
        return args[valueIndex];
    }

    /** Exit code when a deck named on the command line holds a card the card database doesn't know. */
    public static final int EXIT_UNKNOWN_CARD = 3;

    /**
     * Stops the process when the deck holds a card the card database couldn't resolve. Without this, Forge
     * loads such a card as an unsupported placeholder that never enters the game, so the match silently runs
     * a card short. Prints one {@code Unknown card in deck "<deck>": "<card>"} line per card to stderr and
     * exits with {@link #EXIT_UNKNOWN_CARD}. Returns the deck unchanged (or null) otherwise.
     */
    public static Deck exitOnUnknownCards(final Deck deck) {
        final List<String> problems = unknownCardLines(deck);
        if (problems.isEmpty()) {
            return deck;
        }
        exitWith(EXIT_UNKNOWN_CARD, problems);
        return deck; // not reached
    }

    /** One {@code Unknown card in deck "<deck>": "<card>"} line per card the card database couldn't resolve. */
    private static List<String> unknownCardLines(final Deck deck) {
        final List<String> lines = new ArrayList<>();
        if (deck != null) {
            for (final String cardName : deck.getUnsupportedCardNames()) {
                lines.add("Unknown card in deck \"" + deck.getName() + "\": \"" + cardName + "\"");
            }
        }
        return lines;
    }

    private static void exitWith(final int code, final List<String> stderrLines) {
        for (final String line : stderrLines) {
            System.err.println(line);
        }
        System.err.flush();
        System.exit(code);
    }

    private static void checkSeatDecksForUnknownCards(final GuiLaunchOptions options) {
        final List<String> problems = seatDeckUnknownCards(options);
        if (!problems.isEmpty()) {
            exitWith(EXIT_UNKNOWN_CARD, problems);
        }
    }

    private static List<String> seatDeckUnknownCards(final GuiLaunchOptions options) {
        final IStorage<Deck> store = deckStoreFor(options.format);
        final List<String> problems = new ArrayList<>();
        for (final String deckName : options.seatDecks) {
            if (deckName != null) {
                problems.addAll(unknownCardLines(findDeck(store, deckName)));
            }
        }
        return problems;
    }

    /** Exit code of a handed-off launch whose deck the running Forge has no deck named like. */
    public static final int EXIT_DECK_NOT_FOUND = 2;
    /** Exit code of a handed-off launch the running Forge didn't take: the player kept the current match or screen. */
    public static final int EXIT_HANDOFF_DECLINED = 4;

    /** What a running Forge did with a launch handed to it: exit code for the launching process and lines for its stderr. */
    static final class HandoffResult {
        final int exitCode;
        final List<String> lines;

        HandoffResult(final int exitCode, final List<String> lines) {
            this.exitCode = exitCode;
            this.lines = lines;
        }
    }

    /**
     * Runs on the EDT of the Forge that is already open, for the arguments of a later {@code gui ...} launch
     * (see {@link InstanceHandoff}): reloads the deck folders so a deck written just before (a MaMo rematch)
     * is found, checks the decks like a fresh launch does, leaves a running match only if the player concedes
     * it, then sets up the Constructed lobby as a fresh launch would and presses Start once every seat holds
     * its deck. A launch naming no deck only brings the lobby up.
     */
    static HandoffResult runHandedOffLaunch(final String[] args) {
        final GuiLaunchOptions options;
        try {
            options = parseGuiLaunchOptions(args);
        } catch (IllegalArgumentException ex) {
            return new HandoffResult(1, List.of(ex.getMessage()));
        }

        FDeckChooser.reloadDecksFromDisk();
        final IStorage<Deck> store = deckStoreFor(options.format);
        final List<String> missing = new ArrayList<>();
        for (final String deckName : options.seatDecks) {
            if (deckName != null && findDeck(store, deckName) == null) {
                missing.add("Deck not found: \"" + deckName + "\"");
            }
        }
        if (!missing.isEmpty()) {
            return new HandoffResult(EXIT_DECK_NOT_FOUND, missing);
        }
        final List<String> unknown = seatDeckUnknownCards(options);
        if (!unknown.isEmpty()) {
            return new HandoffResult(EXIT_UNKNOWN_CARD, unknown);
        }

        bringWindowToFront();
        if (highestSeat(options) < 0) {
            // Nothing to play (a plain `gui` launch): showing the open Forge is all it asks for.
            return new HandoffResult(0, List.of("Forge handoff: brought the open Forge to the front"));
        }
        final String keptMatch = leaveOpenMatches(options);
        if (keptMatch != null) {
            return new HandoffResult(EXIT_HANDOFF_DECLINED, List.of(keptMatch));
        }
        if (!Singletons.getControl().ensureScreenActive(FScreen.HOME_SCREEN)) {
            return new HandoffResult(EXIT_HANDOFF_DECLINED, List.of("Forge stayed on its current screen"));
        }

        final GameLobby lobby = VSubmenuConstructed.SINGLETON_INSTANCE.getGameLobby();
        final VLobby vLobby = VSubmenuConstructed.SINGLETON_INSTANCE.getLobby();
        final int highestSeat = highestSeat(options);
        if (highestSeat >= 0) {
            vLobby.selectOnlyVariant(resolveVariant(options.format));
            final int seats = Math.min(Math.max(2, highestSeat + 1), lobby.getSlotLimit());
            while (lobby.getNumberOfSlots() < seats) {
                lobby.addSlot();
            }
            while (lobby.getNumberOfSlots() > seats) {
                lobby.removeSlot(lobby.getNumberOfSlots() - 1);
            }
        }
        for (int seat = 0; seat < lobby.getNumberOfSlots() && seat < MAX_CLI_SEATS; seat++) {
            final String name = options.seatNames[seat] == null ? "" : options.seatNames[seat].trim();
            if (!name.isEmpty()) {
                lobby.getSlot(seat).setName(name);
            }
        }
        vLobby.update(true);
        CHomeUI.SINGLETON_INSTANCE.itemClick(EDocID.HOME_CONSTRUCTED);
        // Only now, after the lobby changes above: each of them can make a seat save the deck it still shows into
        // the very preference this writes, which put the old deck back.
        applyGuiLaunchOptions(options);
        // Force: a seat already showing a deck of this name would otherwise keep the copy from before the reload.
        vLobby.updateDeckPanel();
        if (highestSeat >= 0) {
            startWhenSeated(lobby, vLobby, options.seatDecks.clone());
        }
        return new HandoffResult(0, List.of("Forge handoff: the running Forge took over this launch"));
    }

    /**
     * Closes the open match tabs for a handed-off launch. A game still running is only left when the player agrees
     * (one prompt for all of them); it then ends as a loss, with no further concede or win/lose prompts. Returns
     * null when no match tab is left, otherwise why the launch was not taken over.
     */
    private static String leaveOpenMatches(final GuiLaunchOptions options) {
        final List<FScreen> matches = Singletons.getView().getNavigationBar().getMatchScreens();
        boolean running = false;
        for (final FScreen screen : matches) {
            if (screen.getController() instanceof CMatchUI ui) {
                if (ui.isNetGame()) {
                    return "Forge is in an online game; leave it in Forge first";
                }
                running |= ui.getGameView() != null && !ui.getGameView().isGameOver();
            }
        }
        if (running) {
            final StringBuilder seats = new StringBuilder();
            for (final String deck : options.seatDecks) {
                if (deck != null) {
                    seats.append(seats.length() == 0 ? "" : " vs ").append(deck);
                }
            }
            final String prompt = "Another launch asks Forge to start a new match"
                    + (seats.length() == 0 ? "" : ":\n" + seats) + "\n\nLeave the current match? The game still running counts as a loss.";
            if (!FOptionPane.showConfirmDialog(prompt, "Start a new match?", "Leave match", "Keep playing", false)) {
                return "The player kept the current match open in Forge";
            }
        }
        for (final FScreen screen : matches) {
            if (screen.getController() instanceof CMatchUI ui) {
                ui.abandonForNewMatch();
            }
            if (screen.getView() instanceof VMatchUI view) {
                view.armBypassConcedeOnClose();
            }
            screen.close();
        }
        return Singletons.getView().getNavigationBar().getMatchScreens().isEmpty() ? null : "A match tab in Forge could not be closed";
    }

    /** Presses Start once every seat named on the command line holds its deck (the deck lists load asynchronously). */
    private static void startWhenSeated(final GameLobby lobby, final VLobby vLobby, final String[] seatDecks) {
        final long deadline = System.currentTimeMillis() + 20_000;
        final javax.swing.Timer timer = new javax.swing.Timer(200, null);
        timer.addActionListener(e -> {
            boolean seated = true;
            for (int seat = 0; seat < seatDecks.length; seat++) {
                if (seatDecks[seat] == null) {
                    continue;
                }
                final LobbySlot slot = lobby.getSlot(seat);
                if (slot == null || slot.getDeck() == null || !seatDecks[seat].equals(slot.getDeck().getName())) {
                    seated = false;
                    break;
                }
            }
            if (seated) {
                timer.stop();
                vLobby.clickStart();
            } else if (System.currentTimeMillis() > deadline) {
                timer.stop();
                System.err.println("[Handoff] The lobby did not seat every deck within 20 s; leaving it open for the player to start.");
            }
        });
        timer.start();
    }

    private static void bringWindowToFront() {
        final java.awt.Frame frame = Singletons.getView().getFrame();
        if ((frame.getExtendedState() & java.awt.Frame.ICONIFIED) != 0) {
            frame.setExtendedState(frame.getExtendedState() & ~java.awt.Frame.ICONIFIED);
        }
        // Windows refuses toFront() to a process that isn't in the foreground, which left the concede prompt
        // behind other windows; a moment of always-on-top raises the frame (and the dialogs it owns) anyway.
        final boolean wasOnTop = frame.isAlwaysOnTop();
        frame.setAlwaysOnTop(true);
        frame.toFront();
        frame.requestFocus();
        frame.setAlwaysOnTop(wasOnTop);
    }

    private static int highestSeat(final GuiLaunchOptions options) {
        int highestSeat = -1;
        for (int seat = 0; seat < MAX_CLI_SEATS; seat++) {
            if (options.seatDecks[seat] != null) {
                highestSeat = seat;
            }
        }
        return highestSeat;
    }

    /** The lobby variant a --format stands for (null for plain constructed). Needs Localizer, so only after startup. */
    private static GameType resolveVariant(final GuiDeckFormat format) {
        if (format.variantName != null) {
            for (final GameType gt : GameType.values()) {
                if (gt.name().equals(format.variantName)) {
                    return gt;
                }
            }
        }
        return null;
    }

    private static IStorage<Deck> deckStoreFor(final GuiDeckFormat format) {
        final CardCollections decks = FModel.getDecks();
        switch (format) {
            case OATHBREAKER: return decks.getOathbreaker();
            case TINYLEADERS: return decks.getTinyLeaders();
            case BRAWL: return decks.getBrawl();
            case CONSTRUCTED: return decks.getConstructed();
            case COMMANDER:
            default: return decks.getCommander();
        }
    }

    /** The deck with this name in the store or any of its subfolders; null if there is none. */
    private static Deck findDeck(final IStorage<Deck> store, final String name) {
        final Deck deck = store.get(name);
        if (deck != null) {
            return deck;
        }
        for (final IStorage<Deck> folder : store.getFolders()) {
            final Deck found = findDeck(folder, name);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    private static void applyGuiLaunchOptions(final GuiLaunchOptions options) {
        // Plain system property (not a PlayerPanel call): PlayerPanel's static init needs the skin, which isn't loaded yet.
        if (options.guaranteeCardsUnderTest) {
            System.setProperty("forge.guaranteeCardsUnderTestP1", "true");
        }
        for (int seat = 0; seat < MAX_CLI_SEATS; seat++) {
            final String name = options.seatNames[seat] == null ? "" : options.seatNames[seat].trim();
            if (!name.isEmpty()) {
                System.setProperty(CLI_SEAT_NAME_PROPERTY_PREFIX + seat, name);
            }
        }
        final int highestSeat = highestSeat(options);
        if (highestSeat < 0) {
            return;
        }
        // Seats 3+ only exist once the lobby adds them; two seats is the lobby's own default.
        if (highestSeat >= 2) {
            System.setProperty(CLI_PLAYER_COUNT_PROPERTY, Integer.toString(highestSeat + 1));
        }

        final ForgePreferences prefs = FModel.getPreferences();
        final String deckPrefix = options.format.deckTypeName + ";";

        for (int seat = 0; seat <= highestSeat; seat++) {
            if (options.seatDecks[seat] == null || seat >= options.format.prefKeys.length) {
                continue;
            }
            final String prefValue = deckPrefix + options.seatDecks[seat];
            System.err.println("[DECK-PRESELECT] Writing P" + (seat + 1) + " pref to " + options.format.prefKeys[seat] + ": " + prefValue);
            prefs.setPref(options.format.prefKeys[seat], prefValue);
        }

        // Resolve GameType by name now that Localizer is ready
        final Set<GameType> variants = EnumSet.noneOf(GameType.class);
        final GameType variant = resolveVariant(options.format);
        if (variant != null) {
            variants.add(variant);
        }
        // Set variant in memory only — lobby reads in-memory prefs; no save() here
        // to avoid accidentally overwriting user preferences mid-session.
        prefs.setPref(FPref.UI_LOBBY_SETUP, GameLobby.variantsSetup(variants));
    }

    private static void printGuiUsage() {
        System.out.println("GUI mode usage:");
        System.out.println("  java -jar <jar> gui [--format commander|oathbreaker|tinyleaders|brawl|constructed] [--deck <name>] [--deck2 <name>] [--deck3..--deck8 <name>] [--name1..--name8 <player>] [--guarantee-cards-under-test]");
        System.out.println("  java -jar <jar> --deck <name> [--deck2 <name>] [--format <format>]");
    }

    @SuppressWarnings("deprecation")
    @Override
    protected void finalize() throws Throwable {
        try {
            ExceptionHandler.unregisterErrorHandling();
        } finally {
            super.finalize();
        }
    }

    // disallow instantiation
    private Main() {
    }
}
