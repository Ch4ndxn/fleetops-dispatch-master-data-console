import com.example.core.*
fun main(){
    val c=ActivityClock()
    fun point(n:Int,v:Double?=0.0,dc:String?=null,acc:Double=5.0)=c.sample(n*1000L,23.0,85.0,acc,v,dc,true)
    check(point(10,3.0).kind==ActivityKind.TRAVELING)
    check(point(20).kind==ActivityKind.TRAVELING)
    check(point(40).kind==ActivityKind.IDLE)
    check(point(60,2.0,"Test DC").kind==ActivityKind.IN_DC)
    val a=point(90)
    check(a.travel==30000L && a.idle==20000L && a.inside==30000L)
    check(point(89)==a)
    check(point(160).idle==20000L)
    check(point(170,acc=90.0).kind==null)
    check(point(180).idle==20000L)
    check(c.sample(190000L,23.001,85.0,5.0,null,null,true).kind==ActivityKind.TRAVELING)
    check(c.sample(200000L,23.001,85.0,5.0,null,null,false).kind==null)
    check(ActivityClock().sample(210000L,23.0,85.0,5.0,0.0,null,true).idle==0L)
    println("Activity checks passed")
}