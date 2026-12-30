const {initializeTestEnvironment,assertFails,assertSucceeds}=require('@firebase/rules-unit-testing');
const {doc,setDoc,getDoc,deleteDoc}=require('firebase/firestore');
(async()=>{
 const env=await initializeTestEnvironment({projectId:'demo-void',firestore:{host:'127.0.0.1',port:8787,rules:require('fs').readFileSync('firestore.rules','utf8')}});
 try{
 const ref=(id,verified=true)=>doc((id?env.authenticatedContext(id,{email_verified:verified}):env.unauthenticatedContext()).firestore(),'users/alice/void/library');
 const a=ref('alice'),b=ref('bob'),guest=ref(null),data={payload:'{"theme":"Shadow"}'};
 await assertSucceeds(setDoc(a,data));await assertSucceeds(getDoc(a));
 await assertFails(getDoc(b));await assertFails(setDoc(b,data));await assertFails(deleteDoc(b));await assertFails(getDoc(guest));await assertFails(setDoc(guest,data));await assertFails(setDoc(ref('alice',false),data));await assertFails(setDoc(a,{...data,audio:'bad'}));await assertFails(setDoc(a,{payload:2}));await assertSucceeds(deleteDoc(a));console.log("11 checks passed")
 }finally{await env.cleanup()}
})().catch(e=>{console.error(e);process.exitCode=1})
