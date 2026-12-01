package forge.game.log;

import forge.game.Game;
import forge.game.GameRules;
import forge.game.GameStage;
import forge.game.card.Card;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;
import forge.item.IPaperCard;
import forge.util.MyRandom;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Per-game state of a branch replay ({@code sim -r ... -swap old=new -branch draw -bs seed}) and of the
 * P1 draw/cast tally behind the NEVER_CAST report.
 *
 * <p>The branch point is the moment P1 draws its card under test (the swap target, else the deck's
 * CardsUnderTest), or the end of the mulligans if that card is in the kept opening hand. There the table
 * state is printed as a {@code BRANCH} line and kept for the replay meta; with {@code -branch draw} the
 * forced play sequence also ends for every seat and the RNG is reset to the branch seed.</p>
 */
public class ReplayBranch {

    /** The table at the branch point, as printed on the BRANCH line and written to meta.branch. */
    public static final class Info {
        public final int turn;
        public final Map<String, Integer> life;
        public final int permanents;
        public final Map<String, Integer> hands;
        public final boolean divergedBefore;

        Info(int turn, Map<String, Integer> life, int permanents, Map<String, Integer> hands, boolean divergedBefore) {
            this.turn = turn;
            this.life = life;
            this.permanents = permanents;
            this.hands = hands;
            this.divergedBefore = divergedBefore;
        }

        public String toLine() {
            return "BRANCH turn=" + turn + " life=" + join(life) + " permanents=" + permanents + " hands=" + join(hands);
        }

        private static String join(Map<String, Integer> m) {
            final StringBuilder sb = new StringBuilder();
            for (Map.Entry<String, Integer> e : m.entrySet()) {
                if (sb.length() > 0) {
                    sb.append(',');
                }
                sb.append(e.getKey()).append(':').append(e.getValue());
            }
            return sb.toString();
        }
    }

    private final Game game;
    private boolean reached = false;
    private boolean divergedBefore = false;
    private Info info = null;
    private final Map<String, Integer> p1Drawn = new LinkedHashMap<>();
    private final Set<String> p1Cast = new HashSet<>();

    public ReplayBranch(Game game) {
        this.game = game;
    }

    // ---- name helpers ------------------------------------------------------------------------------

    /** "Fire // Ice" -> "Fire"; plain names unchanged. */
    public static String frontFace(String name) {
        if (name == null) {
            return null;
        }
        final int i = name.indexOf(" // ");
        return (i >= 0 ? name.substring(0, i) : name).trim();
    }

    /** True if both names are the same card, comparing front faces (double-faced and split cards). */
    public static boolean sameCard(String a, String b) {
        return a != null && b != null && frontFace(a).equals(frontFace(b));
    }

    /** A copy of {@code names} with every entry naming {@code from} replaced by {@code to}. */
    public static List<String> applySwap(List<String> names, String from, String to) {
        final List<String> out = new ArrayList<>(names.size());
        for (String n : names) {
            out.add(sameCard(n, from) ? to : n);
        }
        return out;
    }

    /** "P1".."Pn" by seat (registration order), stable after players are eliminated. */
    public static String seatId(Player p) {
        return "P" + (p.getGame().getRegisteredPlayers().indexOf(p) + 1);
    }

    /** The printed card's name, front face only (so a transformed or split card counts as one card). */
    private static String cardKey(Card c) {
        final IPaperCard pc = c.getPaperCard();
        return frontFace(pc != null ? pc.getName() : c.getName());
    }

    // ---- state ----------------------------------------------------------------------------------------

    public boolean isReached() {
        return reached;
    }

    public Info getInfo() {
        return info;
    }

    /** False once the branch point of a {@code -branch draw} replay has passed: the AI then plays freely. */
    public boolean isForcedPlayActive() {
        return !(reached && game.getRules().isBranchOnDraw());
    }

    /** A recorded play could not be made; prints REPLAY_DIVERGED. */
    public void noteDiverged(int recordedTurn, Player p, String cardName) {
        if (!reached) {
            divergedBefore = true;
        }
        System.out.println("REPLAY_DIVERGED turn=" + recordedTurn + " player=" + seatId(p) + " card=" + cardName);
    }

    private boolean armed() {
        return game.getRules().isBranchReport() && !reached;
    }

    private Player p1() {
        return game.getRegisteredPlayers().isEmpty() ? null : game.getRegisteredPlayers().get(0);
    }

    private boolean isTarget(Card c) {
        final GameRules rules = game.getRules();
        final String key = cardKey(c);
        if (rules.getReplaySwapTo() != null) {
            return sameCard(key, rules.getReplaySwapTo());
        }
        final Player p1 = p1();
        if (p1 == null || p1.getRegisteredPlayer() == null || p1.getRegisteredPlayer().getDeck() == null) {
            return false;
        }
        for (String name : p1.getRegisteredPlayer().getDeck().getCardsUnderTest()) {
            if (sameCard(key, name)) {
                return true;
            }
        }
        return false;
    }

    private void tallyDraw(Card c) {
        if (c.isLand()) {
            return;
        }
        p1Drawn.merge(cardKey(c), 1, Integer::sum);
    }

    // ---- hooks -----------------------------------------------------------------------------------------

    /** Player.drawCard: a card was just drawn. Opening-hand draws are handled by {@link #afterMulligans()}. */
    public void onCardDrawn(Player p, Card c) {
        if (game.getAge() != GameStage.Play || p != p1()) {
            return;
        }
        tallyDraw(c);
        if (armed() && isTarget(c)) {
            reach();
        }
    }

    /** GameAction.startGame: the mulligans are over, the kept hands are final. */
    public void afterMulligans() {
        final Player p1 = p1();
        if (p1 == null) {
            return;
        }
        boolean targetInHand = false;
        for (Card c : p1.getCardsIn(ZoneType.Hand)) {
            tallyDraw(c);
            targetInHand |= isTarget(c);
        }
        if (armed() && targetInHand) {
            reach();
        }
    }

    /** MagicStack.add: a spell was cast. */
    public void onSpellCast(SpellAbility sp) {
        if (sp == null || !sp.isSpell() || sp.getHostCard() == null || sp.getActivatingPlayer() != p1()) {
            return;
        }
        p1Cast.add(cardKey(sp.getHostCard()));
    }

    private void reach() {
        reached = true;
        final Map<String, Integer> life = new LinkedHashMap<>();
        final Map<String, Integer> hands = new LinkedHashMap<>();
        for (Player p : game.getRegisteredPlayers()) {
            life.put(seatId(p), p.getLife());
            hands.put(seatId(p), p.getCardsIn(ZoneType.Hand).size());
        }
        info = new Info(game.getPhaseHandler().getTurn(), life, game.getCardsIn(ZoneType.Battlefield).size(), hands,
                divergedBefore);
        final GameRules rules = game.getRules();
        if (rules.isBranchOnDraw() && rules.getBranchSeed() != null) {
            MyRandom.setRandom(new Random(rules.getBranchSeed()));
        }
        System.out.println(info.toLine());
    }

    /** P1 cards (front-face name) drawn at least once but never cast, with how often each was drawn. */
    public Map<String, Integer> getNeverCast() {
        final Map<String, Integer> out = new LinkedHashMap<>();
        for (Map.Entry<String, Integer> e : p1Drawn.entrySet()) {
            if (!p1Cast.contains(e.getKey())) {
                out.put(e.getKey(), e.getValue());
            }
        }
        return out;
    }
}
