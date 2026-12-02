package com.winlator.nlee;

import java.util.Collections;
import java.util.List;

/** Validates a container-scoped runtime preference without changing global package activation. */
public final class NleeContainerRuntimeProfile {
    public static final String BOX64_VERSION_KEY = "nlee_box64_version";
    public enum Status { USE_WINLATOR_DEFAULT, INSTALLED_SELECTION, UNAVAILABLE_SELECTION }

    public static final class Resolution {
        public final Status status;
        public final String version;
        private Resolution(Status status, String version) {
            this.status = status;
            this.version = version;
        }
    }

    private NleeContainerRuntimeProfile() {}

    public static Resolution resolveBox64(String requestedVersion, List<String> installedVersions) {
        String requested = requestedVersion == null ? "" : requestedVersion.trim();
        if (requested.isEmpty()) return new Resolution(Status.USE_WINLATOR_DEFAULT, "");
        if (!isSafeVersionToken(requested)) {
            return new Resolution(Status.UNAVAILABLE_SELECTION, "");
        }
        List<String> installed = installedVersions == null
                ? Collections.<String>emptyList() : installedVersions;
        for (String version : installed) {
            if (requested.equals(version)) {
                return new Resolution(Status.INSTALLED_SELECTION, requested);
            }
        }
        return new Resolution(Status.UNAVAILABLE_SELECTION, "");
    }

    private static boolean isSafeVersionToken(String value) {
        return value.matches("[A-Za-z0-9][A-Za-z0-9._-]{0,63}");
    }
}
