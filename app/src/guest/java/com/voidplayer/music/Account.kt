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


@Composable fun Logout(u:Ui){}
@Composable fun AccountPage(u:Ui,backup:Boolean){
 Column(if(backup)Modifier else Modifier.verticalScroll(rememberScrollState()).padding(18.dp)){
  if(!backup){PageTop(u,"Account");LinkRow("Local profile",R.drawable.ic_user_round){u.go("Profile")}}
  Heading(if(backup)"Cloud sync" else "Guest mode")
  Note("This build has no Firebase project configured. Your library works offline. Use Backup & sync for local exports.")
  if(!backup)Pill("Continue as guest",true){u.nav.popBackStack()}
 }
}


@Composable fun AccountIdentity(app:Ink,content:@Composable ()->Unit){content()}

@Composable fun WelcomeAccount(u:Ui){
    WelcomeFrame{
        Note("This local build has no Firebase configuration.")
        Button(onClick={u.enterPlayer()}){Text("Continue as Guest")}
    }
}
