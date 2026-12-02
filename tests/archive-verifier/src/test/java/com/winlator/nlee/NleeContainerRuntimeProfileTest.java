package com.winlator.nlee;

import org.junit.Test;
import java.util.Arrays;
import static org.junit.Assert.*;

public class NleeContainerRuntimeProfileTest {
    @Test public void emptyPreferenceUsesOriginalWinlatorRuntime() {
        NleeContainerRuntimeProfile.Resolution result =
                NleeContainerRuntimeProfile.resolveBox64("", Arrays.asList("0.4.4"));
        assertEquals(NleeContainerRuntimeProfile.Status.USE_WINLATOR_DEFAULT, result.status);
        assertEquals("", result.version);
    }

    @Test public void installedVersionIsResolvedOnlyForThatContainer() {
        NleeContainerRuntimeProfile.Resolution result =
                NleeContainerRuntimeProfile.resolveBox64("0.4.4", Arrays.asList("0.4.4", "0.4.3"));
        assertEquals(NleeContainerRuntimeProfile.Status.INSTALLED_SELECTION, result.status);
        assertEquals("0.4.4", result.version);
    }

    @Test public void missingVersionFallsBackWithoutChangingGlobalActivation() {
        NleeContainerRuntimeProfile.Resolution result =
                NleeContainerRuntimeProfile.resolveBox64("0.5.0", Arrays.asList("0.4.4"));
        assertEquals(NleeContainerRuntimeProfile.Status.UNAVAILABLE_SELECTION, result.status);
        assertEquals("", result.version);
    }

    @Test public void malformedVersionIsRejected() {
        NleeContainerRuntimeProfile.Resolution result =
                NleeContainerRuntimeProfile.resolveBox64("../outside", Arrays.asList("../outside"));
        assertEquals(NleeContainerRuntimeProfile.Status.UNAVAILABLE_SELECTION, result.status);
    }

    @Test public void nullInstalledListIsSafe() {
        NleeContainerRuntimeProfile.Resolution result =
                NleeContainerRuntimeProfile.resolveBox64("0.4.4", null);
        assertEquals(NleeContainerRuntimeProfile.Status.UNAVAILABLE_SELECTION, result.status);
    }
}
