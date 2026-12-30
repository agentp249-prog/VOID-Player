package com.voidplayer.music
import androidx.compose.runtime.Composable
fun driveOwner(app:Ink):String?=null
fun startDriveIdentity(app:Ink){}
suspend fun DriveSpace.freshToken():String=throw DriveIssue("Account configuration is missing.")
fun DriveSpace.expire(token:String){}
@Composable fun ConnectDrive(space:DriveSpace){Note("Configure Firebase to use Drive.")}

