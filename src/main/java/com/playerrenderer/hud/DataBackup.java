package com.playerrenderer.hud;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Function;

/**
 * Snapshot of an entity's fields that the doll bends for one frame, put back afterwards.
 *
 * <p>Restoring runs in reverse order of saving, so entries that depend on each other (the sneak flag of the local
 * player and its movement input, say) unwind the way they were wound.</p>
 */
public class DataBackup<T> {
    private final T target;
    private final List<DataBackupEntry<T, ?>> entries;
    private final Object[] values;

    public DataBackup(T target, List<DataBackupEntry<T, ?>> entries) {
        this.target = target;
        this.entries = new ArrayList<>(entries);
        this.values = new Object[entries.size()];
    }

    public final void save() {
        for (int i = 0; i < entries.size(); i++) {
            values[i] = entries.get(i).saver.apply(target);
        }
    }

    @SuppressWarnings("unchecked")
    public final void restore() {
        for (int i = entries.size() - 1; i >= 0; i--) {
            ((BiConsumer<T, Object>) entries.get(i).restorer).accept(target, values[i]);
        }
    }

    public static class DataBackupEntry<U, V> {
        private final Function<U, V> saver;
        private final BiConsumer<U, V> restorer;

        public DataBackupEntry(Function<U, V> saver, BiConsumer<U, V> restorer) {
            this.saver = saver;
            this.restorer = restorer;
        }
    }
}
