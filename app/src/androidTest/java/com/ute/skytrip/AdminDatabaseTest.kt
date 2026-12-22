package com.ute.skytrip

import android.database.sqlite.SQLiteDatabase
import android.content.Context
import android.content.ContextWrapper
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.ute.skytrip.data.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class AdminDatabaseTest {
    private val context: Context by lazy {
        val testStorage = ApplicationProvider.getApplicationContext<Context>().createDeviceProtectedStorageContext()
        object : ContextWrapper(testStorage) { override fun getApplicationContext(): Context = this }
    }

    @Test fun v1MigrationPreservesRowsAddsRoleAndEnforcesForeignKeys() = runBlocking {
        val name = "migration-${UUID.randomUUID()}.db"
        val file = context.getDatabasePath(name)
        file.parentFile?.mkdirs()
        val old = SQLiteDatabase.openOrCreateDatabase(file, null)
        old.execSQL("CREATE TABLE accounts (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, email TEXT NOT NULL, phone TEXT NOT NULL, secret TEXT NOT NULL, birth TEXT NOT NULL, gender TEXT NOT NULL, nationality TEXT NOT NULL, avatar TEXT NOT NULL)")
        old.execSQL("CREATE UNIQUE INDEX index_accounts_email ON accounts(email)")
        old.execSQL("CREATE UNIQUE INDEX index_accounts_phone ON accounts(phone)")
        old.execSQL("CREATE TABLE passengers (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, owner INTEGER NOT NULL, name TEXT NOT NULL, birth TEXT NOT NULL, gender TEXT NOT NULL, nationality TEXT NOT NULL, documentType TEXT NOT NULL, document TEXT NOT NULL)")
        old.execSQL("CREATE INDEX index_passengers_owner ON passengers(owner)")
        old.execSQL("CREATE TABLE bookings (code TEXT NOT NULL PRIMARY KEY, owner INTEGER NOT NULL, attempt TEXT NOT NULL, status TEXT NOT NULL, createdAt INTEGER NOT NULL, payload TEXT NOT NULL)")
        old.execSQL("CREATE INDEX index_bookings_owner ON bookings(owner)")
        old.execSQL("CREATE UNIQUE INDEX index_bookings_attempt ON bookings(attempt)")
        old.execSQL("CREATE TABLE alerts (id TEXT NOT NULL PRIMARY KEY, owner INTEGER NOT NULL, type TEXT NOT NULL, title TEXT NOT NULL, message TEXT NOT NULL, time INTEGER NOT NULL, bookingCode TEXT, coupon TEXT)")
        old.execSQL("CREATE INDEX index_alerts_owner ON alerts(owner)")
        old.execSQL("INSERT INTO accounts VALUES (1,'Demo','demo@skytrip.vn','0905123456','pbkdf2','1990','Nam','Việt Nam','')")
        old.execSQL("INSERT INTO accounts VALUES (2,'User','user@skytrip.vn','0905123457','pbkdf2','','Khác','Việt Nam','')")
        old.execSQL("INSERT INTO passengers VALUES (10,2,'Passenger','01/01/1990','Khác','Việt Nam','CCCD','123')")
        old.execSQL("INSERT INTO bookings VALUES ('PNR-1',2,'attempt-1','CONFIRMED',123,'{}')")
        old.execSQL("INSERT INTO alerts VALUES ('alert-1',2,'Thông báo','Test','Giữ lại',456,NULL,NULL)")
        old.execSQL("CREATE TABLE room_master_table (id INTEGER PRIMARY KEY, identity_hash TEXT)")
        old.execSQL("INSERT INTO room_master_table VALUES (42,'08832252548f327ed007b617804fd96e')")
        old.version = 1
        old.close()

        val db = Room.databaseBuilder(context, SkyDatabase::class.java, name)
            .addMigrations(SkyDatabase.MIGRATION_1_2, SkyDatabase.MIGRATION_2_3).build()
        try {
            val sql = db.openHelper.writableDatabase
            assertEquals(3, sql.version)
            assertEquals(2, sql.query("SELECT COUNT(*) FROM accounts").use { it.moveToFirst(); it.getInt(0) })
            assertEquals(AccountRole.SUPER_ADMIN, sql.query("SELECT role FROM accounts WHERE id=1").use { it.moveToFirst(); it.getString(0) })
            assertEquals(AccountRole.USER, sql.query("SELECT role FROM accounts WHERE id=2").use { it.moveToFirst(); it.getString(0) })
            for (table in listOf("passengers", "bookings", "alerts")) {
                val fk = sql.query("PRAGMA foreign_key_list(`$table`)")
                assertTrue("$table must reference accounts", fk.use { it.moveToFirst() })
            }
            assertEquals(1, sql.query("SELECT COUNT(*) FROM passengers").use { it.moveToFirst(); it.getInt(0) })
            assertEquals(1, sql.query("SELECT COUNT(*) FROM bookings WHERE code='PNR-1'").use { it.moveToFirst(); it.getInt(0) })
            assertEquals(1, sql.query("SELECT COUNT(*) FROM alerts WHERE id='alert-1'").use { it.moveToFirst(); it.getInt(0) })
            assertEquals(7, sql.query("SELECT COUNT(*) FROM airports").use { it.moveToFirst(); it.getInt(0) })
            assertEquals(3, sql.query("SELECT COUNT(*) FROM airlines").use { it.moveToFirst(); it.getInt(0) })
            assertEquals(1, db.dao().filterAdminAccounts("demo", null).first().size)
            val indices = sql.query("PRAGMA index_list(accounts)").use { cursor ->
                buildSet { while (cursor.moveToNext()) add(cursor.getString(cursor.getColumnIndexOrThrow("name"))) }
            }
            assertTrue("unique email index must survive", "index_accounts_email" in indices)
            assertTrue("unique phone index must survive", "index_accounts_phone" in indices)
            sql.execSQL("DELETE FROM accounts WHERE id=2")
            for (table in listOf("passengers", "bookings", "alerts")) {
                assertEquals(0, sql.query("SELECT COUNT(*) FROM `$table`").use { it.moveToFirst(); it.getInt(0) })
            }
            val invalid = runCatching { sql.execSQL("INSERT INTO passengers(owner,name,birth,gender,nationality,documentType,document) VALUES (99,'X','','','','','')") }
            assertTrue("orphan owner insert must fail", invalid.isFailure)
        } finally {
            db.close()
            context.deleteDatabase(name)
        }
    }

    @Test fun v1MigrationWithOrphansRollsBackAndKeepsSourceRows() {
        val name = "orphan-migration-${UUID.randomUUID()}.db"
        val file = context.getDatabasePath(name)
        file.parentFile?.mkdirs()
        val old = SQLiteDatabase.openOrCreateDatabase(file, null)
        old.execSQL("CREATE TABLE accounts (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, email TEXT NOT NULL, phone TEXT NOT NULL, secret TEXT NOT NULL, birth TEXT NOT NULL, gender TEXT NOT NULL, nationality TEXT NOT NULL, avatar TEXT NOT NULL)")
        old.execSQL("CREATE TABLE passengers (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, owner INTEGER NOT NULL, name TEXT NOT NULL, birth TEXT NOT NULL, gender TEXT NOT NULL, nationality TEXT NOT NULL, documentType TEXT NOT NULL, document TEXT NOT NULL)")
        old.execSQL("CREATE TABLE bookings (code TEXT NOT NULL PRIMARY KEY, owner INTEGER NOT NULL, attempt TEXT NOT NULL, status TEXT NOT NULL, createdAt INTEGER NOT NULL, payload TEXT NOT NULL)")
        old.execSQL("CREATE TABLE alerts (id TEXT NOT NULL PRIMARY KEY, owner INTEGER NOT NULL, type TEXT NOT NULL, title TEXT NOT NULL, message TEXT NOT NULL, time INTEGER NOT NULL, bookingCode TEXT, coupon TEXT)")
        old.execSQL("INSERT INTO passengers VALUES (7,404,'Orphan','01/01/1990','Khác','Việt Nam','CCCD','kept')")
        old.execSQL("CREATE TABLE room_master_table (id INTEGER PRIMARY KEY, identity_hash TEXT)")
        old.execSQL("INSERT INTO room_master_table VALUES (42,'08832252548f327ed007b617804fd96e')")
        old.version = 1
        old.close()

        val db = Room.databaseBuilder(context, SkyDatabase::class.java, name).addMigrations(SkyDatabase.MIGRATION_1_2, SkyDatabase.MIGRATION_2_3).build()
        try { assertTrue("migration must stop safely on an orphan", runCatching { db.openHelper.writableDatabase }.isFailure) }
        finally { db.close() }
        val stillV1 = SQLiteDatabase.openDatabase(file.absolutePath, null, SQLiteDatabase.OPEN_READWRITE)
        try {
            assertEquals(1, stillV1.version)
            assertEquals(1, stillV1.rawQuery("SELECT COUNT(*) FROM passengers WHERE id=7 AND owner=404", null).use { it.moveToFirst(); it.getInt(0) })
            assertEquals(0, stillV1.rawQuery("SELECT COUNT(*) FROM pragma_table_info('accounts') WHERE name='role'", null).use { it.moveToFirst(); it.getInt(0) })
        } finally {
            stillV1.close()
            context.deleteDatabase(name)
        }
    }

    @Test fun rolesAreDatabaseCheckedAndCannotRemoveLastAdmin() = runBlocking {
        context.deleteDatabase("skytrip.db")
        val repo = SkyRepository(context)
        val accountsDb = Room.databaseBuilder(context, SkyDatabase::class.java, "skytrip.db").build()
        val demoId = try {
            accountsDb.dao().addAccount(Account(name = "Admin", email = "admin-role@skytrip.test", phone = "0990000001",
                secret = "not-used-by-this-role-test", role = AccountRole.SUPER_ADMIN))
        } finally { accountsDb.close() }
        val suffix = UUID.randomUUID().toString().take(8)
        val email = "role-$suffix@skytrip.vn"
        repo.register(com.ute.skytrip.model.Contact("Role User", email, "092" + System.currentTimeMillis().toString().takeLast(7)), "SkyTrip-123", SkyRepository.DEMO_OTP)
        val userId = repo.preferences.accountId.first()
        assertEquals(AccountRole.USER, repo.account(userId).first()?.role)
        assertTrue(runCatching { repo.bookings(userId + 1).first() }.exceptionOrNull() is SkyException)
        assertTrue(runCatching { repo.adminAccounts(userId).first() }.exceptionOrNull() is SkyException)
        assertTrue(runCatching { repo.setAccountRole(userId, userId, AccountRole.ADMIN) }.exceptionOrNull() is SkyException)
        repo.preferences.signIn(demoId)
        val adminId = demoId
        assertTrue(repo.adminAccounts(adminId).first().isNotEmpty())
        repo.setAccountRole(adminId, userId, AccountRole.ADMIN)
        repo.setAccountRole(adminId, userId, AccountRole.USER)
        assertTrue(runCatching { repo.setAccountRole(adminId, adminId, AccountRole.USER) }.exceptionOrNull() is SkyException)
        repo.setAccountRole(adminId, userId, AccountRole.ADMIN)
        assertTrue(runCatching { repo.setAccountRole(adminId, adminId, AccountRole.USER) }.exceptionOrNull() is SkyException)
        assertEquals(AccountRole.SUPER_ADMIN, repo.account(adminId).first()?.role)
        repo.preferences.signIn(userId)
        assertEquals(AccountRole.ADMIN, repo.account(userId).first()?.role)
        assertTrue(runCatching { repo.setAccountRole(userId, userId, AccountRole.USER) }.exceptionOrNull() is SkyException)
        assertEquals(AccountRole.ADMIN, repo.account(userId).first()?.role)
        repo.preferences.signOut()
    }
}
