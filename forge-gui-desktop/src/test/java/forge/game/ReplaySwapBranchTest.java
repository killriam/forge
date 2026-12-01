package forge.game;

import forge.game.log.ReplayBranch;
import org.testng.annotations.Test;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

import static org.testng.AssertJUnit.*;

/** Branch replay building blocks: -swap name matching and the seat-keyed reading of a recorded game. */
public class ReplaySwapBranchTest {

    @Test
    public void swapReplacesEveryRecordedCopyMatchingByFrontFace() {
        final List<String> recorded = List.of("Island", "Fire // Ice", "Sol Ring", "Fire");
        assertEquals(List.of("Island", "Abrade", "Sol Ring", "Abrade"),
                ReplayBranch.applySwap(recorded, "Fire", "Abrade"));
        assertEquals(List.of("Island", "Abrade", "Sol Ring", "Abrade"),
                ReplayBranch.applySwap(recorded, "Fire // Ice", "Abrade"));
        // X=X keeps the same card; a "Front // Back" entry is written as the given name, which still matches it
        assertEquals(List.of("Island", "Fire", "Sol Ring", "Fire"), ReplayBranch.applySwap(recorded, "Fire", "Fire"));
        assertTrue(ReplayBranch.sameCard("Delver of Secrets // Insectile Aberration", "Delver of Secrets"));
        assertFalse(ReplayBranch.sameCard("Fireball", "Fire"));
    }

    @Test
    public void recordedPlaysAndMulligansAreKeyedBySeat() throws IOException {
        final File f = File.createTempFile("branch-replay", ".json");
        f.deleteOnExit();
        Files.writeString(f.toPath(), "{\"meta\": {\"players\": {"
                + "\"P1\": {\"name\": \"Ai(1)-Base deck\"}, \"P2\": {\"name\": \"Ai(2)-Opp\"}}},"
                + "\"events\": ["
                + "{\"t\": \"T0.PREGAME\", \"a\": \"P2\", \"type\": \"MULLIGAN\", \"data\": {\"decision\": \"mulligan\"}},"
                + "{\"t\": \"T0.PREGAME\", \"a\": \"P2\", \"type\": \"MULLIGAN\", \"data\": {\"decision\": \"mulligan\"}},"
                + "{\"t\": \"T1.MP1\", \"a\": \"P1\", \"type\": \"PLAY_LAND\", \"data\": {\"card_name\": \"Island\"}},"
                + "{\"t\": \"T1.MP2:1\", \"a\": \"P1\", \"type\": \"CAST\", \"data\": {\"card_name\": \"Sol Ring\"}},"
                + "{\"t\": \"T2.COMBAT:2\", \"a\": \"P2\", \"type\": \"CAST\", \"data\": {\"card_name\": \"Shock\"}},"
                + "{\"t\": \"T2.COMBAT:2\", \"a\": \"SYS\", \"type\": \"DRAW\", \"data\": {\"card_name\": \"X\"}}"
                + "]}", StandardCharsets.UTF_8);

        final ReplayPlaySequenceParser.SeatReplay r = ReplayPlaySequenceParser.parseBySeat(f);

        assertEquals(List.of("Island", "Sol Ring"), r.plays.get("P1"));
        assertEquals(List.of("T1.MP1", "T1.MP2:1"), r.times.get("P1"));
        assertEquals(List.of("Shock"), r.plays.get("P2"));
        assertNull("not keyed by lobby name", r.plays.get("Ai(1)-Base deck"));
        assertEquals(Integer.valueOf(0), r.mulligans.get("P1"));
        assertEquals(Integer.valueOf(2), r.mulligans.get("P2"));
    }
}
