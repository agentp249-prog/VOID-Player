package com.voidplayer.music

import android.accounts.Account
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.google.android.gms.auth.api.identity.*
import com.google.android.gms.common.api.Scope
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.*
import kotlinx.coroutines.tasks.await

private fun identity(app:Ink)=if(FirebaseApp.getApps(app).isEmpty())null else FirebaseAuth.getInstance()
fun driveOwner(app:Ink):String?=identity(app)?.currentUser?.takeIf{it.isEmailVerified&&!it.email.isNullOrBlank()}?.uid?.let{digest(it.toByteArray())}
fun startDriveIdentity(app:Ink){
    val client=identity(app)?:return
    app.drive.switchTo(driveOwner(app))
    client.addAuthStateListener{app.drive.switchTo(driveOwner(app))}
}
private fun DriveSpace.authRequest():AuthorizationRequest{
    require(driveOwner(app)==owner)
    val email=identity(app)?.currentUser?.email?:throw DriveIssue("Sign in again.")
    return AuthorizationRequest.builder().setAccount(Account(email,"com.google"))
        .setRequestedScopes(listOf(Scope("https://www.googleapis.com/auth/drive.file"))).build()
}
suspend fun DriveSpace.freshToken():String{
    checkOwner()
    val result=try{Identity.getAuthorizationClient(app).authorize(authRequest()).await()}catch(e:CancellationException){throw e}
    catch(_:Exception){throw DriveIssue("Reconnect Google Drive to renew access.")}
    checkOwner()
    return result.accessToken?:throw DriveIssue("Drive needs approval. Reconnect to continue.")
}
fun DriveSpace.expire(token:String){runCatching{com.google.android.gms.auth.GoogleAuthUtil.clearToken(app,token)}}
@Composable fun ConnectDrive(space:DriveSpace){
    val client=Identity.getAuthorizationClient(LocalContext.current)
    val scope=rememberCoroutineScope()
    var busy by remember{mutableStateOf(false)}
    fun complete(result:AuthorizationResult){
        val token=result.accessToken
        if(token==null){space.message.value="Drive permission was not granted.";return}
        space.action{
            val profile=about(token)
            val mail=profile.getJSONObject("user").optString("emailAddress")
            if(mail.isBlank()||!mail.equals(identity(app)?.currentUser?.email,true))throw DriveIssue("Use the Google account matching your verified VØID email.")
            connect()
            refresh()
        }
    }
    val launcher=rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()){reply->
        busy=false
        try{complete(client.getAuthorizationResultFromIntent(reply.data))}
        catch(_:Exception){space.message.value="Drive connection canceled or not approved."}
    }
    Button(enabled=!busy,onClick={
        busy=true
        scope.launch{
            try{
                val result=client.authorize(space.authRequest()).await()
                if(result.hasResolution())launcher.launch(IntentSenderRequest.Builder(requireNotNull(result.pendingIntent)).build())
                else{busy=false;complete(result)}
            }catch(e:CancellationException){throw e}
            catch(_:Exception){busy=false;space.message.value="Check the matching Android Google account, Drive API and consent settings."}
        }
    }){Text(if(busy)"Waiting for Google…" else if(space.connected.collectAsState().value)"Reconnect Drive" else "Connect Google Drive")}
}

