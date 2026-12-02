package com.winlator.nlee;

/** Dependency-free host regression tests for Android TAR path policy. */
public final class NleeArchivePathPolicyTest {
    private static int assertions;

    public static void main(String[] args) {
        acceptsSafeEntries();
        rejectsTraversalAndMalformedPaths();
        rejectsDuplicateAndCaseCollidingPaths();
        rejectsFileDirectoryAncestorConflictsInBothOrders();
        rejectsUtf8PathOverflow();
        System.out.println("NleeArchivePathPolicyTest: " + assertions + " assertions passed");
    }

    private static void acceptsSafeEntries() {
        NleeArchivePathPolicy policy = new NleeArchivePathPolicy();
        policy.accept("runtime/", true);
        policy.accept("runtime/bin/", true);
        policy.accept("runtime/bin/box64", false);
        pass();
    }

    private static void rejectsTraversalAndMalformedPaths() {
        reject(() -> NleeArchivePathPolicy.validatePath("../escape", false));
        reject(() -> NleeArchivePathPolicy.validatePath("/absolute", false));
        reject(() -> NleeArchivePathPolicy.validatePath("a\\b", false));
        reject(() -> NleeArchivePathPolicy.validatePath("a//b", false));
        reject(() -> NleeArchivePathPolicy.validatePath("a/./b", false));
        reject(() -> NleeArchivePathPolicy.validatePath("a/../b", false));
        reject(() -> NleeArchivePathPolicy.validatePath("bad\u0001name", false));
    }

    private static void rejectsDuplicateAndCaseCollidingPaths() {
        NleeArchivePathPolicy exact = new NleeArchivePathPolicy();
        exact.accept("runtime/", true);
        reject(() -> exact.accept("runtime/", true));

        NleeArchivePathPolicy folded = new NleeArchivePathPolicy();
        folded.accept("Runtime/", true);
        reject(() -> folded.accept("runtime/", true));
    }

    private static void rejectsFileDirectoryAncestorConflictsInBothOrders() {
        NleeArchivePathPolicy fileFirst = new NleeArchivePathPolicy();
        fileFirst.accept("runtime", false);
        reject(() -> fileFirst.accept("runtime/bin/file", false));

        NleeArchivePathPolicy childFirst = new NleeArchivePathPolicy();
        childFirst.accept("runtime/bin/file", false);
        reject(() -> childFirst.accept("runtime", false));

        NleeArchivePathPolicy caseConflict = new NleeArchivePathPolicy();
        caseConflict.accept("Runtime/BIN/file", false);
        reject(() -> caseConflict.accept("runtime", false));
    }

    private static void rejectsUtf8PathOverflow() {
        StringBuilder path = new StringBuilder();
        for (int i = 0; i < 2049; i++) path.append('é');
        reject(() -> NleeArchivePathPolicy.validatePath(path.toString(), false));
    }

    private static void reject(Runnable action) {
        try {
            action.run();
            throw new AssertionError("Expected policy rejection");
        } catch (IllegalArgumentException expected) {
            assertions++;
        }
    }

    private static void pass() {
        assertions++;
    }
}
