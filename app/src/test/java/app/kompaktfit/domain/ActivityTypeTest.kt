package app.kompaktfit.domain

import com.garmin.fit.Sport
import com.garmin.fit.SubSport
import org.junit.Assert.assertEquals
import org.junit.Test

class ActivityTypeTest {
    @Test
    fun trailAndBikeTypesHaveDistinctFitMappings() {
        assertEquals(Sport.RUNNING, ActivityType.TRAIL_RUN.fitSport)
        assertEquals(SubSport.TRAIL, ActivityType.TRAIL_RUN.fitSubSport)
        assertEquals(Sport.CYCLING, ActivityType.ROAD_RIDE.fitSport)
        assertEquals(SubSport.ROAD, ActivityType.ROAD_RIDE.fitSubSport)
        assertEquals(SubSport.MOUNTAIN, ActivityType.MOUNTAIN_BIKE.fitSubSport)
    }

    @Test
    fun unknownLegacyValuesUseRoadRun() {
        assertEquals(ActivityType.ROAD_RUN, ActivityType.fromStored(null))
        assertEquals(ActivityType.ROAD_RUN, ActivityType.fromStored("removed_type"))
    }
}
