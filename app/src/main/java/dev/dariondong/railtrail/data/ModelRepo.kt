package dev.dariondong.railtrail.data

/** The loaded timetable model, shared with the local subscription service. */
object ModelRepo {
    @Volatile
    var current: Model? = null
}
