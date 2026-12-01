package forge.util.storage;

import java.io.File;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Function;

public class StorageNestedFolders<T> extends StorageBase<IStorage<T>> {
    private final File thisFolder;

    public StorageNestedFolders(File thisFolder, Iterable<File> subfolders, Function<File, IStorage<T>> factory) {
        super("<Subfolders>", thisFolder.getPath(), new HashMap<>());
        this.thisFolder = thisFolder;
        for (File sf : subfolders) {
            IStorage<T> newUnit = factory.apply(sf);
            map.put(sf.getName(), newUnit);
        }
    }

    /**
     * Brings the subfolder list in line with disk: existing subfolders are reloaded in place, new ones
     * are added, and ones no longer on disk are dropped.
     */
    public void reload(Iterable<File> current, Function<File, IStorage<T>> factory) {
        final Set<String> onDisk = new HashSet<>();
        for (File sf : current) {
            onDisk.add(sf.getName());
            final IStorage<T> existing = map.get(sf.getName());
            if (existing == null) {
                map.put(sf.getName(), factory.apply(sf));
            } else if (existing instanceof StorageImmediatelySerialized<T> storage) {
                storage.reload();
            }
        }
        map.keySet().retainAll(onDisk);
    }

    // need code implementations for folder create/delete operations

    @Override
    public void add(IStorage<T> item) {
        File subdir = new File(thisFolder, item.getName());
        subdir.mkdir();

        // TODO: save recursively the passed IStorage
        throw new UnsupportedOperationException("method is not implemented");
    }

    @Override
    public void delete(String itemName) {
        File subdir = new File(thisFolder, itemName);
        IStorage<T> f = map.remove(itemName);

        // TODO: Clear all that files from disk
        if (f != null) {
            subdir.delete(); // won't work if not empty;
        }
    }
}
