package com.voidplayer.music

import android.content.Intent
import android.net.Uri
import android.os.*
import androidx.activity.ComponentActivity
import androidx.activity.compose.*
import androidx.activity.result.contract.ActivityResultContracts.*
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.*
import androidx.media3.common.Player
import androidx.media3.session.*
import androidx.navigation.compose.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import kotlin.math.*
import java.util.Calendar


import androidx.credentials.*
import androidx.datastore.preferences.core.*
import androidx.compose.ui.text.input.PasswordVisualTransformation
import com.google.firebase.auth.*
import com.google.firebase.FirebaseApp
import com.google.firebase.firestore.*
import com.google.android.libraries.identity.googleid.*
import kotlinx.coroutines.tasks.await
import org.json.JSONObject

private fun auth(app:Ink)=if(FirebaseApp.getApps(app).isEmpty())null else FirebaseAuth.getInstance()
@Composable private fun session(auth:FirebaseAuth?):FirebaseUser?{
 var user by remember{mutableStateOf(auth?.currentUser)}
 DisposableEffect(auth){
  val listener=FirebaseAuth.AuthStateListener{user=it.currentUser}
  auth?.addAuthStateListener(listener)
  onDispose{auth?.removeAuthStateListener(listener)}
 }
 return user
}
private fun cloudDoc(user:FirebaseUser)=FirebaseFirestore.getInstance().document("users/"+user.uid+"/void/library")
private fun allowedKey(k:String)=
 k in setOf("theme","appearance","layout","mono","reduce","lyricStyle","lyricFont","classic","haptic","minimal","colorPrimary","colorAccent","colorText","colorBackground")
private suspend fun transfer(app:Ink,user:FirebaseUser,upload:Boolean):String{
 user.reload().await()
 require(user.isEmailVerified)
 user.getIdToken(true).await()
 val ref=cloudDoc(user)
 if(upload){
  val raw=withContext(Dispatchers.Default){JSONObject(app.prefs.value.filterKeys(::allowedKey)).toString()}
  require(raw.toByteArray().size<800000)
  ref.set(mapOf("payload" to raw)).await()
  return "Cloud snapshot saved"
 }
 val raw=ref.get(Source.SERVER).await().getString("payload")?:return "No backup found"
 val values=withContext(Dispatchers.Default){
  val obj=JSONObject(raw)
  obj.keys().asSequence().filter(::allowedKey).associateWith{obj.getString(it)}
 }
 require(auth(app)?.currentUser?.uid==user.uid)
 app.storage.edit{prefs->values.forEach{(k,v)->prefs[stringPreferencesKey(k)]=v}}
 return "Cloud settings merged"
}
@Composable fun Logout(u:Ui){
 val client=auth(u.app)?:return
 val scope=rememberCoroutineScope()
 if(activeAccount.current!=null)LinkRow("Sign out",R.drawable.ic_log_out){
  client.signOut()
  scope.launch{runCatching{CredentialManager.create(u.app).clearCredentialState(ClearCredentialStateRequest())}}
 }
}
@Composable fun AccountPage(u:Ui,backup:Boolean,first:Boolean=false,back:()->Unit={}){
 val app=u.app
 val client=auth(app)
 val user=activeAccount.current
 val context=LocalContext.current
 var email by remember{mutableStateOf("")}
 var secret by remember{mutableStateOf("")}
 var busy by remember{mutableStateOf(false)}
 var msg by remember{mutableStateOf("")}
 val scope=rememberCoroutineScope()
 fun execute(action:suspend ()->String){
  if(busy)return
  busy=true
  scope.launch{
   try{msg=action()}
   catch(e:CancellationException){throw e}
   catch(e:androidx.credentials.exceptions.GetCredentialCancellationException){msg="Sign-in canceled"}
   catch(e:androidx.credentials.exceptions.NoCredentialException){msg="Add a Google account in Android settings, then try again."}
   catch(e:FirebaseAuthRecentLoginRequiredException){msg="Sign out and sign in again to continue."}
   catch(e:Exception){msg="Could not complete the request. Check sign-in, email verification, connection and project settings."}
   finally{secret="";busy=false}
  }
 }
 Column(if(backup)Modifier else Modifier.verticalScroll(rememberScrollState()).padding(18.dp)){
  if(!backup){
   if(first)TextButton(onClick=back){Text("← Back")} else{PageTop(u,"Account");Avatar(u,64){u.go("Profile")}}
   Spacer(Modifier.height(12.dp))
   if(user==null)Heading("Welcome to VØID")
  } else Heading("Cloud sync")
  if(client==null){Note("Firebase is unconfigured. Guest playback is ready.");return@Column}
  if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
  if(msg.isNotEmpty())Note(msg)
  if(backup){
   Note("Appearance and player settings only. For portable playlists, likes and history, use VØID Cloud → Privacy.")
   if(user==null)Pill("Sign in"){u.go("Account")}
   else Strip{
    Pill("Upload"){u.confirm("Replace your Firestore snapshot with settings only? Older playlist backups in this snapshot will be replaced."){execute{transfer(app,user,true)}}}
    Pill("Restore"){u.confirm("Merge your cloud snapshot and overwrite matching local entries?"){execute{transfer(app,user,false)}}}
   }
  }else if(user==null){
   Note("Sign in for optional cloud backup. Your music stays on this device.")
   OutlinedTextField(email,{email=it.trim()},label={Text("Email")},singleLine=true)
   OutlinedTextField(secret,{secret=it},label={Text("Password")},visualTransformation=PasswordVisualTransformation(),singleLine=true)
   Strip{
    Pill("Sign in",true){execute{client.signInWithEmailAndPassword(email,secret).await();"Signed in"}}
    Pill("Register"){execute{client.createUserWithEmailAndPassword(email,secret).await().user!!.sendEmailVerification().await();"Verification email sent"}}
   }
   Pill("Reset password"){execute{client.sendPasswordResetEmail(email).await();"Check your inbox"}}
   val webId=app.resources.getIdentifier("void_web_client","string",app.packageName)
   val clientId=if(webId!=0)app.getString(webId).trim() else ""
   if(clientId.isEmpty())Note("Google sign-in requires an updated Firebase configuration. You can still listen offline.")
   else Pill("Continue with Google",true){execute{

    googleLogin(context,clientId,client)
    "Signed in"
   }}
   if(first)Pill("Continue as Guest"){u.enterPlayer()} else Pill("Continue offline"){u.nav.popBackStack()}
  }else{
   if(first){LaunchedEffect(user.uid){u.enterPlayer()};return@Column}
   Heading(user.displayName?:"Listener");Note(user.email.orEmpty())
   Pill("Edit account name"){u.ask("Display name",user.displayName.orEmpty()){name->execute{
    user.updateProfile(UserProfileChangeRequest.Builder().setDisplayName(name).build()).await()
    app.set("profile",name);"Display name updated"
   }}}
   if(!user.isEmailVerified)Pill("Send verification"){execute{user.sendEmailVerification().await();"Check your email"}}
   Pill("Check verification"){execute{user.reload().await();app.drive.switchTo(driveOwner(app));if(user.isEmailVerified)"Verified" else "Check your inbox"}}
   Pill("Backup & sync"){u.go("Backup")}
   Logout(u)
   Pill("Delete account"){u.confirm("Delete your settings snapshot and Firebase account? Drive files remain. To delete them first, cancel and open VØID Cloud → Privacy. Local data stays here. Recent login may be required."){execute{
    cloudDoc(user).delete().await()
    user.delete().await()
    "Account deleted"
   }}}
  }
 }
}



private val activeAccount=compositionLocalOf<FirebaseUser?>{null}
@Composable fun AccountIdentity(app:Ink,content:@Composable ()->Unit){
    val client=remember(app){auth(app)}
    val account=session(client)
    CompositionLocalProvider(activeAccount provides account,accountName provides account?.displayName.orEmpty().ifBlank{"Guest"},
        accountPhoto provides account?.photoUrl?.toString().orEmpty(),content=content)
}

private suspend fun googleLogin(context:android.content.Context,clientId:String,client:FirebaseAuth){
    val option=GetSignInWithGoogleOption.Builder(clientId).build()
    val req=GetCredentialRequest.Builder().addCredentialOption(option).build()
    val credential=CredentialManager.create(context).getCredential(context,req).credential
    val token=GoogleIdTokenCredential.createFrom(credential.data).idToken
    client.signInWithCredential(GoogleAuthProvider.getCredential(token,null)).await()

}
@Composable fun WelcomeAccount(u:Ui){
    val client=remember{auth(u.app)}
    val user=activeAccount.current
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    var email by rememberSaveable{mutableStateOf(false)}
    var busy by remember{mutableStateOf(false)}
    var status by remember{mutableStateOf("")}
    val webId=u.app.resources.getIdentifier("void_web_client","string",u.app.packageName)
    val id=if(webId!=0)u.app.getString(webId) else ""
    if(user!=null){LaunchedEffect(user.uid){u.enterPlayer()};return}
    if(email){BackHandler{email=false};AccountPage(u,false,true){email=false};return}
    WelcomeFrame{
        if(client!=null&&id.isNotEmpty())Button(onClick={
            busy=true;status=""
            scope.launch{
                try{googleLogin(context,id,client)}
                catch(e:CancellationException){throw e}
                catch(e:androidx.credentials.exceptions.GetCredentialCancellationException){status="Sign-in canceled."}
                catch(e:androidx.credentials.exceptions.NoCredentialException){status="Add a Google account in Android settings or continue as a guest."}
                catch(e:Exception){status="Google sign-in unavailable. Check your connection and try again."}
                finally{busy=false}
            }
        },modifier=Modifier.fillMaxWidth().heightIn(min=52.dp),enabled=!busy){Text("Continue with Google")}
        if(client!=null)OutlinedButton(onClick={email=true},modifier=Modifier.fillMaxWidth().heightIn(min=52.dp),enabled=!busy){Text("Continue with Email")}
        TextButton(onClick={u.enterPlayer()},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),enabled=!busy){Text("Continue as Guest")}
        if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
        if(status.isNotEmpty())Note(status)
    }
}
