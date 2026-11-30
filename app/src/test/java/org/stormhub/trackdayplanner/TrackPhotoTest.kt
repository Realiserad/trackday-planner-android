package org.stormhub.trackdayplanner

import org.junit.Assert.assertEquals
import org.junit.Test
import org.stormhub.trackdayplanner.data.GENERIC_TRACK_PHOTO
import org.stormhub.trackdayplanner.data.trackPhoto

class TrackPhotoTest {
    @Test
    fun builtInTrackGetsItsOwnPhoto() {
        assertEquals(R.drawable.track_falkenberg, trackPhoto(56.9755, 12.5680).drawable)
    }

    @Test
    fun trackdayNearABuiltInTrackGetsItsPhoto() {
        // About 1 km from Falkenbergs Motorbana, e.g. the phone's location in the paddock.
        assertEquals(R.drawable.track_falkenberg, trackPhoto(56.9845, 12.5680).drawable)
    }

    @Test
    fun trackdayElsewhereGetsTheGenericPhoto() {
        assertEquals(GENERIC_TRACK_PHOTO, trackPhoto(59.3293, 18.0686))
    }

    @Test
    fun builtInTrackWithoutAPhotoGetsTheGenericPhoto() {
        // Ring Knutstorp
        assertEquals(GENERIC_TRACK_PHOTO, trackPhoto(55.9875, 13.1153))
    }
}
