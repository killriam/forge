package forge.util.storage;

import forge.deck.Deck;
import forge.deck.io.DeckSerializer;
import forge.deck.io.DeckStorage;
import org.testng.annotations.Test;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;

import static org.testng.AssertJUnit.*;

/**
 * Reload from disk: a deck folder changed by another program while Forge runs (e.g. a MaMo rematch
 * deck written by the Connector) must be visible after reload(), in the same storage instance.
 */
public class StorageReloadTest {

    private static File write(File dir, String name, String comment) {
        final Deck d = new Deck(name);
        d.setComment(comment);
        final File f = new File(dir, name + ".dck");
        DeckSerializer.writeDeck(d, f);
        return f;
    }

    private static StorageImmediatelySerialized<Deck> storageFor(File dir) {
        return new StorageImmediatelySerialized<>("Test decks", new DeckStorage(dir, dir.getPath()), true);
    }

    @Test
    public void reloadPicksUpAddedChangedAndDeletedFiles() throws IOException {
        final File dir = Files.createTempDirectory("storage-reload").toFile();
        write(dir, "Kept", "v1");
        final File gone = write(dir, "Gone", "x");
        final StorageImmediatelySerialized<Deck> storage = storageFor(dir);
        assertEquals(2, storage.size());

        write(dir, "Kept", "v2");                 // changed by another program
        write(dir, "Rematch", "new");             // written while Forge runs
        assertTrue(gone.delete());                // deleted outside Forge
        assertNull("Not visible before the reload", storage.get("Rematch"));

        storage.reload();

        assertEquals(2, storage.size());
        assertEquals("v2", storage.get("Kept").getComment());
        assertNotNull(storage.get("Rematch"));
        assertNull(storage.get("Gone"));
    }

    @Test
    public void reloadPicksUpDecksInNewAndExistingSubfolders() throws IOException {
        final File dir = Files.createTempDirectory("storage-reload-sub").toFile();
        final File existing = new File(dir, "Existing");
        assertTrue(existing.mkdir());
        write(existing, "Old", "x");
        final StorageImmediatelySerialized<Deck> storage = storageFor(dir);

        write(existing, "AddedInExisting", "y");
        final File added = new File(dir, "Added");
        assertTrue(added.mkdir());
        write(added, "InNewFolder", "z");

        storage.reload();

        assertNotNull(storage.tryGetFolder("Existing").get("AddedInExisting"));
        assertNotNull(storage.tryGetFolder("Added").get("InNewFolder"));
    }
}
