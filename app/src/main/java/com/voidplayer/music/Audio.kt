@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
package com.voidplayer.music

import androidx.media3.common.C
import androidx.media3.common.audio.*
import java.nio.ByteBuffer
import kotlin.math.*

val frequencies=listOf(31,62,125,250,500,1000,2000,4000,8000,16000)
val presets=mapOf(
"Flat" to "0,0,0,0,0,0,0,0,0,0","Bass Boost" to "5,4,3,1,0,0,0,0,0,0","Deep Bass" to "6,5,2,0,-1,0,0,0,1,0",
"Vocal" to "-3,-2,-1,0,2,3,3,2,0,-1","Rock" to "3,3,1,-1,-2,0,2,3,3,1","Pop" to "0,2,3,1,0,2,3,2,0,0",
"Classical" to "2,1,0,0,-1,-1,0,1,2,2","Jazz" to "3,2,0,1,-1,0,1,2,3,2","Electronic" to "4,3,1,0,-2,1,0,2,4,3",
"Hip-Hop" to "4,4,3,1,-1,0,1,0,2,1","Acoustic" to "2,1,1,0,2,2,0,1,2,1","Anime OST" to "2,1,-1,0,1,2,3,2,1,2",
"Cinematic" to "4,2,0,-1,0,1,1,2,3,1","Lo-Fi" to "1,2,3,2,0,-1,-1,-3,-5,-6")
fun levels(p:Prefs)=p("bands").split(",").let{a->List(10){a.getOrNull(it)?.toIntOrNull()?.coerceIn(-9,9)?:0}}

// Peaking biquad in transposed direct form II. Independent delay state per channel.
class Peak(hz:Int,db:Int,rate:Int,channels:Int){
    private val w=2*PI*hz/rate
    private val a=10.0.pow(db/40.0)
    private val alpha=sin(w)/(2*1.4)
    private val scale=1+alpha/a
    private val b0=(1+alpha*a)/scale
    private val b1=-2*cos(w)/scale
    private val b2=(1-alpha*a)/scale
    private val a2=(1-alpha/a)/scale
    private val x=DoubleArray(channels)
    private val y=DoubleArray(channels)
    fun run(v:Double,c:Int):Double{
        val z=v*b0+x[c];x[c]=b1*(v-z)+y[c];y[c]=b2*v-a2*z;return z
    }
}
data class Tuning(val bands:List<Int> = List(10){0},val pre:Int=0,val balance:Int=0)
class Engine:BaseAudioProcessor(){
    @Volatile var tuning=Tuning()
    @Volatile var reactive=false
    @Volatile var capture=false
    @Volatile var peak=0f
    private var analysisPeak=0f
    private var analysisCount=0
    @Volatile var wave=FloatArray(0)
    @Volatile var rate=0
    private var previous:Tuning?=null
    private var filters=emptyList<Peak>()
    private var gain=1.0
    private var count=0
    private val buffer=FloatArray(512)
    fun update(p:Prefs){
        tuning=if(p.on("eq"))Tuning(levels(p),p.num("gain").coerceIn(-18,3),p.num("balance").coerceIn(-100,100)) else Tuning()
    }
    override fun onConfigure(f:AudioProcessor.AudioFormat)=if(f.encoding==C.ENCODING_PCM_16BIT)f else AudioProcessor.AudioFormat.NOT_SET
    override fun onFlush(){peak=0f;analysisPeak=0f;analysisCount=0;previous=null;count=0;rate=inputAudioFormat.sampleRate}
    override fun queueInput(input:ByteBuffer){
        if(!input.hasRemaining())return
        val out=replaceOutputBuffer(input.remaining())
        val channels=inputAudioFormat.channelCount
        val t=tuning
        if(previous!=t){
            filters=frequencies.mapIndexedNotNull{i,hz->if(hz<rate/2&&t.bands[i]!=0)Peak(hz,t.bands[i],rate,channels) else null}
            gain=10.0.pow((t.pre-maxOf(0,t.bands.max()))/20.0)
            previous=t
        }
        val show=capture
        val meter=reactive
        if(meter&&!show&&filters.isEmpty()&&gain==1.0&&t.balance==0){
            var highest=0f
            var index=input.position()
            while(index+2*channels<=input.limit()){
                for(c in 0 until channels)highest=maxOf(highest,kotlin.math.abs(input.getShort(index+c*2)/32768f))
                index+=16*channels
            }
            peak=maxOf(highest,peak*.88f)
            out.put(input);out.flip();return
        }
        if(!meter&&!show&&filters.isEmpty()&&gain==1.0&&t.balance==0){out.put(input);out.flip();return}
        while(input.remaining()>=2*channels){
            var mono=0f
            for(c in 0 until channels){
                var v=input.short*gain
                for(i in filters.indices)v=filters[i].run(v,c)
                if(channels==2)v*=1.0-maxOf(0,if(c==0)t.balance else -t.balance)/100.0
                val sample=v.roundToInt().coerceIn(-32768,32767)
                out.putShort(sample.toShort());mono+=sample/32768f
            }
            if(meter){
                analysisPeak=maxOf(analysisPeak,kotlin.math.abs(mono/channels))
                if(++analysisCount>=512){peak=maxOf(analysisPeak,peak*.88f);analysisPeak=0f;analysisCount=0}
            }
            if(show){buffer[count++]=mono/channels;if(count==buffer.size){wave=buffer.copyOf();count=0}}
        }
        out.flip()
    }
}
fun spectrum(data:FloatArray)=FloatArray(32){k->
    val step=2*PI*(k+1)/data.size
    val coef=2*cos(step)
    var left=0.0;var right=0.0
    for(v in data){val n=v+coef*left-right;right=left;left=n}
    (sqrt(max(0.0,left*left+right*right-coef*left*right))*6/data.size).toFloat().coerceIn(0f,1f)
}
