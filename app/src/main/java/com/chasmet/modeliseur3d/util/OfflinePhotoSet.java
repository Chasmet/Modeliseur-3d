package com.chasmet.modeliseur3d.util;

import java.io.File;
import java.io.IOException;

/**
 * Stage every view before replacing any photo. The commit marker is created last.
 * A process killed between renames will recover the previous set on the next visit.
 * All paths are in the same private directory, guarded by LocalComputeSlot.
 */
public final class OfflinePhotoSet {
    private final File[] targets;
    private final File journal;

    public OfflinePhotoSet(File[] targets) {
        this.targets = targets.clone();
        journal = new File(targets[0].getParentFile(), "offline-workshop-swapping");
    }

    private File backup(int i) { return new File(targets[i].getPath()+".original"); }
    public File incoming(int i) { return new File(targets[i].getPath()+".incoming"); }
    private File absent(int i) { return new File(targets[i].getPath()+".absent"); }

    private static void move(File from, File to) throws IOException {
        if (!from.renameTo(to)) throw new IOException("Impossible de déplacer une photo locale.");
    }

    private static void remove(File file) throws IOException {
        if (file.exists() && !file.delete()) throw new IOException("Stockage des photos indisponible.");
    }

    public void recover() throws IOException {
        if (journal.exists()) {
            for (int i=0; i<targets.length; i++) {
                if (backup(i).exists()) move(backup(i),targets[i]);
                else if (absent(i).exists()) remove(targets[i]);
            }
            remove(journal);
        }
        for (int i=0; i<targets.length; i++) {
            remove(incoming(i));
            remove(backup(i));
            remove(absent(i));
        }
    }

    public void commit() throws IOException {
        for (int i=0; i<targets.length; i++) {
            if (incoming(i).length()==0) throw new IOException("Série de photos incomplète.");
        }
        if (!journal.createNewFile()) throw new IOException("Import précédent à restaurer.");
        try {
            for (int i=0; i<targets.length; i++) {
                if (targets[i].exists()) move(targets[i],backup(i));
                else if (!absent(i).createNewFile()) throw new IOException("Import déjà en cours.");
                move(incoming(i),targets[i]);
            }
            remove(journal);
        } finally {
            recover();
        }
    }
}
