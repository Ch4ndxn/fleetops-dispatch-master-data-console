package com.example.core

enum class ActivityKind(val label:String) { TRAVELING("Traveling"), IDLE("Idle"), IN_DC("In DC") }

data class ShiftActivity(
    val kind: ActivityKind? = null,
    val dc: String? = null,
    val at: Long = 0,
    val travel: Long = 0,
    val idle: Long = 0,
    val inside: Long = 0
) {
    fun time(k:ActivityKind):String {
        val seconds = when(k) {
            ActivityKind.TRAVELING -> travel
            ActivityKind.IDLE -> idle
            ActivityKind.IN_DC -> inside
        } / 1000
        return String.format(java.util.Locale.US,"%02d:%02d:%02d",seconds/3600,seconds/60%60,seconds%60)
    }
}

class ActivityClock(initial: ShiftActivity = ShiftActivity()) {
    private var state=initial
    private var anchor:Pair<Double,Double>?=null
    private var anchorAccuracy=0.0
    private var motionAt=0L

    fun sample(at:Long, lat:Double, lon:Double, accuracy:Double, speed:Double?, dc:String?, hasSites:Boolean):ShiftActivity {
        if(at<=state.at) return state
        val gap=at-state.at
        if(gap>60000 || dc!=null || !hasSites || accuracy !in 0.0..50.0){
            anchor=null
            motionAt=0L
        }
        if(!hasSites || accuracy !in 0.0..50.0) {
            state=state.copy(kind=null,dc=null,at=at)
            return state
        }
        val kind=if(dc!=null) ActivityKind.IN_DC else {
            val origin=anchor
            val moved=origin!=null && GeoMath.distanceMeters(origin.first,origin.second,lat,lon)>maxOf(15.0,anchorAccuracy+accuracy)
            if(origin==null || moved){
                anchor=lat to lon
                anchorAccuracy=accuracy
            }
            if((speed?:0.0)>=1.0 || moved) motionAt=at
            when {
                motionAt>0L && at-motionAt<30000 -> ActivityKind.TRAVELING
                speed==null && origin==null -> null
                else -> ActivityKind.IDLE
            }
        }
        // Accumulate only intervals bounded by reliable fixes in this shift.
        val elapsed=if(gap in 1L..60000L && kind!=null) gap else 0L
        state=state.copy(kind=kind,dc=dc,at=at,
            travel=state.travel+if(state.kind==ActivityKind.TRAVELING) elapsed else 0L,
            idle=state.idle+if(state.kind==ActivityKind.IDLE) elapsed else 0L,
            inside=state.inside+if(state.kind==ActivityKind.IN_DC) elapsed else 0L)
        return state
    }
}
