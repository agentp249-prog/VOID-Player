// Only a local demo project. No credentials are sent to production.
const {initializeApp}=require("firebase/app")
const a=require("firebase/auth")
const assert=require("node:assert/strict")
async function main(){
 const app=initializeApp({projectId:"demo-void",apiKey:"demo-key"})
 const client=a.getAuth(app)
 a.connectAuthEmulator(client,"http://127.0.0.1:9099",{disableWarnings:true})
 const address="tester@example.invalid"
 const password=require("node:crypto").randomUUID()
 const {user}=await a.createUserWithEmailAndPassword(client,address,password)
 const code=async kind=>{
  const res=await fetch("http://127.0.0.1:9099/emulator/v1/projects/demo-void/oobCodes")
  return (await res.json()).oobCodes.find(c=>c.requestType===kind).oobCode
 }
 await a.sendEmailVerification(user)
 await a.applyActionCode(client,await code("VERIFY_EMAIL"))
 await a.reload(user)
 assert(user.emailVerified)
 await a.signOut(client)
 assert(!client.currentUser)
 await a.sendPasswordResetEmail(client,address)
 await a.confirmPasswordReset(client,await code("PASSWORD_RESET"),password+"2")
 const again=await a.signInWithEmailAndPassword(client,address,password+"2")
 await a.deleteUser(again.user)
 assert(!client.currentUser)
 await assert.rejects(a.signInWithEmailAndPassword(client,address,password+"2"))
 console.log("Demo email auth lifecycle passed")
}
main().then(()=>process.exit(0)).catch(e=>{console.error(e.code||e.name);process.exit(1)})
