package com.voidplayer.music

import java.io.InputStream
import java.security.MessageDigest

fun String.isDrive()=startsWith("voiddrive://")
fun driveUri(owner:String,hash:String)="voiddrive://$owner/$hash"
private val fingerprint=Regex("[0-9a-f]{64}")
fun validCloudId(id:String,owner:String):Boolean{
    val hash=id.substringAfterLast('/')
    return fingerprint.matches(owner)&&fingerprint.matches(hash)&&id==driveUri(owner,hash)
}
fun originalHash(input:InputStream,check:()->Unit={}):String{
    val md=MessageDigest.getInstance("SHA-256")
    val bytes=ByteArray(131072)
    while(true){
        check()
        val n=input.read(bytes)
        if(n<0)break
        md.update(bytes,0,n)
    }
    return md.digest().joinToString(""){"%02x".format(it.toInt() and 255)}
}
fun committedBytes(range:String?,length:Long):Long{
    if(range.isNullOrBlank())return 0
    val last=Regex("bytes=0-([0-9]+)").matchEntire(range)?.groupValues?.get(1)?.toLongOrNull()
    require(last!=null&&last in 0 until length)
    return last+1
}
fun mergeLibrary(local:List<Track>,cloud:List<Track>):List<Track>{
    if(cloud.isEmpty())return local
    val paired=cloud.filterNot{it.id.isDrive()}.mapTo(hashSetOf()){it.id}
    return local.map{if(it.id in paired)it.copy(kind="Local + cloud")else it}+cloud.filter{it.id.isDrive()}.distinctBy{it.id}
}
fun rangeHeader(position:Long,length:Long):String{
    require(position>=0 && (length==-1L||length>0))
    return "bytes="+position+"-"+if(length>0)Math.addExact(position,length-1).toString() else ""
}
fun mergeList(old:List<String>,incoming:List<String>):List<String>{
    val known=old.toHashSet()
    return old+incoming.filter{known.add(it)}
}


internal fun driveDenial(response:String):String=when{
    "SERVICE_DISABLED" in response || "accessNotConfigured" in response ->
        "Drive API is disabled for this app. Contact the app publisher."
    "domainPolicy" in response -> "Your organization restricts Drive access. Check with your administrator."
    "ACCESS_TOKEN_SCOPE_INSUFFICIENT" in response || "insufficientPermissions" in response ->
        "Reconnect Drive and approve access to VØID files."
    "insufficientFilePermissions" in response -> "You do not have permission to manage this Drive file."
    else -> "Drive denied this request (403). Check the connected account and try reconnecting."
}
