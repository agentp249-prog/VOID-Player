package com.voidplayer.music

import androidx.room.*
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Entity(primaryKeys=["song","slot"],indices=[Index("fingerprint"),Index("path"),Index("providerId")])
data class Sheet(val song:String,val slot:String,val fingerprint:String,val title:String,val artist:String,
    val album:String,val duration:Long,val providerId:Long,val path:String,val format:String,val saved:Long,
    val offset:Long,val confidence:Int,val edited:Boolean,val source:String,val rights:String,val digest:String,val bytes:Long)
@Entity
data class TaskRow(@PrimaryKey val song:String,val state:String,val message:String)
@Dao interface Sheets{
    @Query("SELECT * FROM Sheet WHERE song=:id") suspend fun forSong(id:String):List<Sheet>
    @Query("SELECT * FROM Sheet WHERE fingerprint=:hash") suspend fun related(hash:String):List<Sheet>
    @Query("SELECT * FROM Sheet") suspend fun all():List<Sheet>
    @Query("SELECT * FROM Sheet") fun observe():Flow<List<Sheet>>
    @Upsert suspend fun put(list:List<Sheet>)
    @Delete suspend fun remove(list:List<Sheet>)
    @Query("SELECT count(*) FROM Sheet WHERE path=:name") suspend fun uses(name:String):Int
    @Query("UPDATE Sheet SET offset=:ms WHERE song=:id") suspend fun adjust(id:String,ms:Long)
    @Query("SELECT * FROM TaskRow") fun tasks():Flow<List<TaskRow>>
    @Query("SELECT * FROM TaskRow WHERE state='Pending' LIMIT 1") suspend fun next():TaskRow?
    @Upsert suspend fun add(rows:List<TaskRow>)
    @Query("DELETE FROM TaskRow") suspend fun reset()
    @Query("UPDATE TaskRow SET state='Pending' WHERE state='Failed'") suspend fun retry()
    @Query("UPDATE TaskRow SET state='Cancelled' WHERE state='Pending'") suspend fun cancel()
}
val upgradeLyrics=object:Migration(1,2){
    override fun migrate(db:SupportSQLiteDatabase){
        db.execSQL("""CREATE TABLE IF NOT EXISTS Sheet (
            song TEXT NOT NULL, slot TEXT NOT NULL, fingerprint TEXT NOT NULL, title TEXT NOT NULL,
            artist TEXT NOT NULL, album TEXT NOT NULL, duration INTEGER NOT NULL, providerId INTEGER NOT NULL,
            path TEXT NOT NULL, format TEXT NOT NULL, saved INTEGER NOT NULL, offset INTEGER NOT NULL,
            confidence INTEGER NOT NULL, edited INTEGER NOT NULL, source TEXT NOT NULL, rights TEXT NOT NULL,
            digest TEXT NOT NULL, bytes INTEGER NOT NULL, PRIMARY KEY(song,slot))""")
        for(k in listOf("fingerprint","path","providerId"))db.execSQL("CREATE INDEX IF NOT EXISTS index_Sheet_$k ON Sheet($k)")
        db.execSQL("CREATE TABLE IF NOT EXISTS TaskRow (song TEXT NOT NULL PRIMARY KEY, state TEXT NOT NULL, message TEXT NOT NULL)")
    }
}
