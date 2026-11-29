package forge.game;

import forge.ai.AITest;
import forge.ai.LobbyPlayerAi;
import forge.deck.CardPool;
import forge.deck.Deck;
import forge.game.card.Card;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.player.RegisteredPlayer;
import forge.game.zone.ZoneType;
import forge.item.PaperCard;
import forge.util.MyRandom;
import org.testng.annotations.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map.Entry;
import java.util.Random;

import static org.testng.AssertJUnit.*;

/**
 * Tests for the Forge side of the slot simulation experiment: the sim options -g (cards under test
 * in a top-N opening window), -ss (canonical library order) and -fp (fixed starting player).
 */
public class SimExperimentOptionsTest extends AITest {

    private Game createGame(Deck deck, int window) {
        initAndCreateGame(); // initializes FModel if needed

        List<RegisteredPlayer> players = new ArrayList<>();
        RegisteredPlayer rp0 = new RegisteredPlayer(deck).setPlayer(new LobbyPlayerAi("p0", null));
        rp0.setGuaranteeCardsUnderTestInOpeningWindow(window);
        players.add(rp0);
        players.add(new RegisteredPlayer(new Deck("OpponentDeck")).setPlayer(new LobbyPlayerAi("p1", null)));

        GameRules rules = new GameRules(GameType.Constructed);
        Match match = new Match(rules, players, "SimExperimentOptionsTest");
        Game game = new Game(players, rules, match);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, game.getPlayers().get(0));
        return game;
    }

    /** 60 Plains with the card under test at the very bottom. Returns the card under test. */
    private Card fillLibrary(Player p0, String underTest) {
        for (int i = 0; i < 60; i++) {
            addCardToZone("Plains", p0, ZoneType.Library);
        }
        return addCardToZone(underTest, p0, ZoneType.Library);
    }

    @Test
    public void window18_movesCardIntoTop18BeforePlay() {
        Deck deck = new Deck("SlotDeck");
        deck.addCardUnderTest("Sol Ring");
        Game game = createGame(deck, 18);
        Player p0 = game.getPlayers().get(0);
        Card solRing = fillLibrary(p0, "Sol Ring");
        game.setAge(GameStage.Mulligan);

        p0.ensureCardsUnderTestInTop10();

        int idx = p0.getZone(ZoneType.Library).getCards().indexOf(solRing);
        assertTrue("Sol Ring should be in the top 18 (idx " + idx + ")", idx >= 0 && idx < 18);
    }

    @Test
    public void window18_leavesMidGameShufflesAlone() {
        Deck deck = new Deck("SlotDeck");
        deck.addCardUnderTest("Sol Ring");
        Game game = createGame(deck, 18);
        Player p0 = game.getPlayers().get(0);
        Card solRing = fillLibrary(p0, "Sol Ring");
        game.setAge(GameStage.Play);

        p0.ensureCardsUnderTestInTop10();

        assertEquals("A mid-game shuffle must not move the card under test", 60,
                p0.getZone(ZoneType.Library).getCards().indexOf(solRing));
    }

    @Test
    public void window18_sameSeedSamePosition() {
        int first = positionAfterGuarantee(42L);
        int second = positionAfterGuarantee(42L);
        assertEquals("The swap uses the seeded RNG, so the same seed gives the same position", first, second);
    }

    private int positionAfterGuarantee(long seed) {
        Deck deck = new Deck("SlotDeck");
        deck.addCardUnderTest("Sol Ring");
        Game game = createGame(deck, 18);
        Player p0 = game.getPlayers().get(0);
        Card solRing = fillLibrary(p0, "Sol Ring");
        game.setAge(GameStage.Mulligan);
        MyRandom.setRandom(new Random(seed));
        p0.ensureCardsUnderTestInTop10();
        return p0.getZone(ZoneType.Library).getCards().indexOf(solRing);
    }

    @Test
    public void guiTop10OptionIsUnchanged() {
        initAndCreateGame();
        RegisteredPlayer rp = new RegisteredPlayer(new Deck("GuiDeck"));
        rp.setGuaranteeCardsUnderTestTop10(true);
        assertEquals(10, rp.getCardsUnderTestWindow());
        assertFalse(rp.isCardsUnderTestBeforePlayOnly());
    }

    @Test
    public void canonicalOrder_variantsDifferOnlyInTheirCardUnderTest() {
        initAndCreateGame();
        List<String> baseline = canonicalNames("Starwinder");
        List<String> candidate = canonicalNames("Enduring Curiosity");

        assertEquals(baseline.size(), candidate.size());
        int last = baseline.size() - 1;
        assertEquals("Starwinder", baseline.get(last));
        assertEquals("Enduring Curiosity", candidate.get(last));
        assertEquals("All other cards must be in the same order", baseline.subList(0, last), candidate.subList(0, last));
    }

    private List<String> canonicalNames(String underTest) {
        CardPool pool = new CardPool();
        for (String name : new String[] {"Sol Ring", "Arcane Signet", "Command Tower", "Counterspell",
                "Swords to Plowshares", "Rhystic Study", "Cultivate", "Lightning Bolt", underTest}) {
            pool.add(name, 1);
        }
        pool.add("Island", 10);
        pool.add("Plains", 10);
        List<String> names = new ArrayList<>();
        for (Entry<PaperCard, Integer> e : Match.canonicalOrder(pool, List.of(underTest))) {
            for (int i = 0; i < e.getValue(); i++) {
                names.add(e.getKey().getName());
            }
        }
        return names;
    }

    @Test
    public void fixedStartingPlayerSetsTheSeat() {
        GameRules rules = new GameRules(GameType.Commander);
        assertFalse(rules.isFixedStartingPlayer());
        rules.setFixedStartingPlayer(2);
        assertTrue(rules.isFixedStartingPlayer());
        assertEquals(2, rules.getReplayStartingPlayerIndex());
        assertFalse("A fixed starting player must not switch on replay mode", rules.isReplayMode());
    }
}
