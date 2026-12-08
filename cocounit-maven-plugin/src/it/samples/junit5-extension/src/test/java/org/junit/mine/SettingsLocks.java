package org.junit.mine;

import org.junit.jupiter.api.parallel.ResourceLocksProvider;

public class SettingsLocks implements ResourceLocksProvider {

    public SettingsLocks() throws ClassNotFoundException {
        Class.forName("p.Settings").getAnnotations();
    }
}
