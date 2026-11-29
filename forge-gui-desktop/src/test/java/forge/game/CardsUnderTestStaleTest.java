package forge.game;

import forge.ai.AITest;
import forge.ai.LobbyPlayerAi;
import forge.deck.Deck;
import forge.deck.DeckSection;
import forge.game.card.Card;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.player.RegisteredPlayer;
import forge.game.zone.ZoneType;
import org.testng.annotations.Test;

import java.util.ArrayList;
import java.util.List;

import static org.testng.AssertJUnit.*;

/**
 * A CardsUnderTest name whose card was taken out of the deck (seen 2026-11-29 with Displacer Kitten
 * after a Deck Editor edit): the guarantee must skip it, and saving in the editor must drop it.
 */
public class CardsUnderTestStaleTest extends AITest {

    @Test
    public void guaranteeSkipsAListedCardTheLibraryDoesNotHold() {
        initAndCreateGame();
        Deck deck = new Deck("EditedDeck");
        deck.addCardUnderTest("Displacer Kitten");

        List<RegisteredPlayer> players = new ArrayList<>();
        RegisteredPlayer rp0 = new RegisteredPlayer(deck).setPlayer(new LobbyPlayerAi("p0", null));
        rp0.setGuaranteeCardsUnderTestTop10(true);
        players.add(rp0);
        players.add(new RegisteredPlayer(new Deck("Opp")).setPlayer(new LobbyPlayerAi("p1", null)));
        GameRules rules = new GameRules(GameType.Constructed);
        Game game = new Game(players, rules, new Match(rules, players, "CardsUnderTestStaleTest"));
        Player p0 = game.getPlayers().get(0);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, p0);
        game.setAge(GameStage.BeforeMulligan);
        for (int i = 0; i < 99; i++) {
            addCardToZone("Plains", p0, ZoneType.Library);
        }
        List<Card> before = new ArrayList<>(p0.getZone(ZoneType.Library).getCards());

        p0.ensureCardsUnderTestInTop10();

        List<Card> after = new ArrayList<>(p0.getZone(ZoneType.Library).getCards());
        assertEquals("No card may be created or removed", 99, after.size());
        assertEquals("The library must be left exactly as it was", before, after);
        for (Card c : after) {
            assertFalse("Displacer Kitten must never appear", "Displacer Kitten".equals(c.getName()));
        }
    }

    @Test
    public void pruneDropsOnlyCardsNoLongerInTheDeck() {
        initAndCreateGame();
        Deck deck = new Deck("EditedDeck");
        deck.getMain().add("Sol Ring", 1);
        deck.getOrCreate(DeckSection.Commander).add("Jace, Vryn's Prodigy", 1);
        deck.addCardUnderTest("Sol Ring");
        deck.addCardUnderTest("Displacer Kitten");
        deck.addCardUnderTest("Jace, Vryn's Prodigy");

        List<String> dropped = deck.pruneCardsUnderTest();

        assertEquals(List.of("Displacer Kitten"), dropped);
        assertEquals(List.of("Sol Ring", "Jace, Vryn's Prodigy"), deck.getCardsUnderTest());
    }

    @Test
    public void pruneEmptiesTheListWhenEveryCardIsGone() {
        initAndCreateGame();
        Deck deck = new Deck("EditedDeck");
        deck.getMain().add("Sol Ring", 1);
        deck.addCardUnderTest("Displacer Kitten");

        deck.pruneCardsUnderTest();

        assertTrue(deck.getCardsUnderTest().isEmpty());
    }
}
