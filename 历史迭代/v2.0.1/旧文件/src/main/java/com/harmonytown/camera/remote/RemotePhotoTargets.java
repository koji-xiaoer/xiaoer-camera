package com.harmonytown.camera.remote;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Optional registry for providers added by future mods or add-ons. */
public final class RemotePhotoTargets {
    private static final Map<String, RemotePhotoTarget> TARGETS = new LinkedHashMap<>();

    private RemotePhotoTargets() {
    }

    public static synchronized void register(RemotePhotoTarget target) {
        if (target == null || target.id() == null || target.id().isBlank()) {
            throw new IllegalArgumentException("Remote target needs a non-empty id");
        }
        if (TARGETS.containsKey(target.id())) {
            throw new IllegalArgumentException("Remote target id already registered: " + target.id());
        }
        TARGETS.put(target.id(), target);
    }

    public static synchronized List<RemotePhotoTarget> all() {
        return List.copyOf(TARGETS.values());
    }
}
