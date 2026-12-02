package com.winlator.nlee;

import java.io.File;
import java.io.IOException;
import java.util.Collections;
import java.util.List;

/**
 * Read-only launch preflight for a container-selected Box64 package.
 * This class never executes a candidate and never changes the active package pointer.
 */
public final class NleeRuntimeLaunchResolver {
    public enum Decision {
        USE_WINLATOR_DEFAULT,
        CANDIDATE_READY_FOR_REVIEW,
        UNAVAILABLE_FALLBACK
    }

    public static final class Result {
        public final Decision decision;
        public final String version;
        public final String reason;
        public final NleeBox64RuntimeLayout.Result layout;
        public final NleeRuntimeDependencyResolver.Result dependencies;

        private Result(Decision decision, String version, String reason,
                NleeBox64RuntimeLayout.Result layout,
                NleeRuntimeDependencyResolver.Result dependencies) {
            this.decision = decision;
            this.version = version;
            this.reason = reason;
            this.layout = layout;
            this.dependencies = dependencies;
        }
    }

    private NleeRuntimeLaunchResolver() {}

    /**
     * @param runtimeStoreRoot app-private filesDir/nlee-runtimes directory
     * @param requestedVersion per-container Box64 version preference
     * @param installedVersions versions discovered in the package store
     * @param approvedSystemLibraryRoots explicitly approved roots for PT_INTERP
     */
    public static Result inspect(File runtimeStoreRoot, String requestedVersion,
            List<String> installedVersions, List<File> approvedSystemLibraryRoots) {
        NleeContainerRuntimeProfile.Resolution selection =
                NleeContainerRuntimeProfile.resolveBox64(requestedVersion,
                        installedVersions == null ? Collections.<String>emptyList() : installedVersions);
        if (selection.status == NleeContainerRuntimeProfile.Status.USE_WINLATOR_DEFAULT) {
            return fallback(Decision.USE_WINLATOR_DEFAULT, "", "No per-container Box64 override");
        }
        if (selection.status != NleeContainerRuntimeProfile.Status.INSTALLED_SELECTION) {
            return fallback(Decision.UNAVAILABLE_FALLBACK, "", "Selected Box64 version is not installed or invalid");
        }
        if (!"0.4.4".equals(selection.version)) {
            return fallback(Decision.UNAVAILABLE_FALLBACK, selection.version,
                    "Box64 version is outside the currently audited compatibility gate");
        }
        try {
            if (runtimeStoreRoot == null || !runtimeStoreRoot.isDirectory()
                    || !samePath(runtimeStoreRoot)) {
                return fallback(Decision.UNAVAILABLE_FALLBACK, selection.version,
                        "Runtime store root is missing or unsafe");
            }
            File component = new File(runtimeStoreRoot, "box64");
            File versionRoot = new File(component, selection.version);
            if (!safeDirectory(component) || !safeDirectory(versionRoot)) {
                return fallback(Decision.UNAVAILABLE_FALLBACK, selection.version,
                        "Selected Box64 package directory is missing or unsafe");
            }
            NleeBox64RuntimeLayout.Result layout = NleeBox64RuntimeLayout.inspect(versionRoot);
            if (!layout.valid) {
                return new Result(Decision.UNAVAILABLE_FALLBACK, selection.version,
                        "Box64 layout validation failed: " + layout.reason, layout, null);
            }
            NleeRuntimeDependencyResolver.Result dependencies =
                    NleeRuntimeDependencyResolver.inspect(versionRoot, layout.executable,
                            approvedSystemLibraryRoots);
            if (!dependencies.ready) {
                return new Result(Decision.UNAVAILABLE_FALLBACK, selection.version,
                        "Static dependency preflight failed", layout, dependencies);
            }
            return new Result(Decision.CANDIDATE_READY_FOR_REVIEW, selection.version,
                    "Static preflight passed; candidate is not executed or selected for launch",
                    layout, dependencies);
        } catch (IOException error) {
            return fallback(Decision.UNAVAILABLE_FALLBACK, selection.version,
                    "Runtime path inspection failed");
        }
    }

    private static boolean safeDirectory(File directory) throws IOException {
        return directory.isDirectory() && samePath(directory);
    }

    private static boolean samePath(File file) throws IOException {
        return file.getCanonicalFile().equals(file.getAbsoluteFile());
    }

    private static Result fallback(Decision decision, String version, String reason) {
        return new Result(decision, version, reason, null, null);
    }
}
