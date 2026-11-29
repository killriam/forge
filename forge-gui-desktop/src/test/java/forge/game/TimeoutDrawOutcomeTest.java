package forge.game;

import forge.ai.AITest;
import forge.game.player.GameLossReason;
import forge.game.player.Player;
import org.testng.annotations.Test;

import static org.testng.AssertJUnit.*;

/**
 * A game ended as a draw from outside the rules (sim timeout: {@code setGameOver(Draw)} with players
 * still in the game) used to mark every remaining player as a winner, so the first seat was reported
 * as having won.
 */
public class TimeoutDrawOutcomeTest extends AITest {

    @Test
    public void drawWithPlayersStillInGame_hasNoWinner() {
        Game game = initAndCreateGame();

        game.setGameOver(GameEndReason.Draw);

        assertTrue("A timeout draw must be a draw", game.getOutcome().isDraw());
        assertNull("A timeout draw must have no winner", game.getOutcome().getWinningLobbyPlayer());
        for (Player p : game.getRegisteredPlayers()) {
            assertFalse(p.getName() + " must not have won", p.getOutcome().hasWon());
        }
    }

    @Test
    public void drawAfterAPlayerLost_keepsTheLoss() {
        Game game = initAndCreateGame();
        Player loser = game.getPlayers().get(1);
        loser.loseConditionMet(GameLossReason.LifeReachedZero, null);

        game.setGameOver(GameEndReason.Draw);

        assertEquals(GameLossReason.LifeReachedZero, loser.getOutcome().lossState);
        assertNull(game.getOutcome().getWinningLobbyPlayer());
    }

    @Test
    public void normalWin_isUnchanged() {
        Game game = initAndCreateGame();
        Player winner = game.getPlayers().get(0);
        game.getPlayers().get(1).loseConditionMet(GameLossReason.LifeReachedZero, null);

        game.setGameOver(GameEndReason.AllOpponentsLost);

        assertFalse(game.getOutcome().isDraw());
        assertEquals(winner.getRegisteredPlayer(), game.getOutcome().getWinningPlayer());
    }
}
