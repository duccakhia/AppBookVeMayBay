package com.ute.skytrip.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.ForeignKey
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Update
import com.ute.skytrip.model.Contact
import com.ute.skytrip.model.Person
import kotlinx.coroutines.flow.Flow

object AccountRole {
    const val SUPER_ADMIN = "SUPER_ADMIN"
    const val ADMIN = "ADMIN"
    const val STAFF = "STAFF"
    const val USER = "USER"
    val all = setOf(SUPER_ADMIN, ADMIN, STAFF, USER)
}

enum class Permission {
    VIEW_DASHBOARD, MANAGE_USERS, MANAGE_PRIVILEGED_ACCOUNTS, VIEW_BOOKINGS,
    UPDATE_BOOKING_STATUS, VIEW_PASSENGERS, MANAGE_CATALOG, VIEW_REPORTS,
    VIEW_ACTIVITY_LOGS, MANAGE_PROMOTIONS, MANAGE_NOTIFICATIONS, VIEW_PAYMENTS, MANAGE_SUPPORT
}

object PermissionChecker {
    private val matrix = mapOf(
        AccountRole.SUPER_ADMIN to Permission.entries.toSet(),
        AccountRole.ADMIN to setOf(Permission.VIEW_DASHBOARD, Permission.MANAGE_USERS, Permission.VIEW_BOOKINGS,
            Permission.UPDATE_BOOKING_STATUS, Permission.VIEW_PASSENGERS, Permission.MANAGE_CATALOG, Permission.VIEW_REPORTS,
            Permission.VIEW_ACTIVITY_LOGS, Permission.MANAGE_PROMOTIONS, Permission.MANAGE_NOTIFICATIONS,
            Permission.VIEW_PAYMENTS, Permission.MANAGE_SUPPORT),
        AccountRole.STAFF to setOf(Permission.VIEW_DASHBOARD, Permission.VIEW_BOOKINGS,
            Permission.UPDATE_BOOKING_STATUS, Permission.VIEW_PASSENGERS, Permission.MANAGE_SUPPORT),
        AccountRole.USER to emptySet()
    )
    fun allows(role: String, permission: Permission) = permission in matrix[role].orEmpty()
}

data class AdminAccount(val id: Long, val name: String, val email: String, val phone: String, val role: String, val isActive: Boolean)
data class AdminBooking(val code: String, val owner: Long, val ownerName: String, val ownerEmail: String,
                        val status: String, val createdAt: Long, val payload: String)
data class AdminStats(val accounts: Int, val admins: Int, val staff: Int, val bookings: Int,
                      val confirmed: Int, val cancelled: Int, val revenue: Long, val flights: Int, val activeFlights: Int)
data class AdminCounts(val accounts: Int, val superAdmins: Int, val admins: Int, val staff: Int, val bookings: Int,
                       val confirmed: Int, val cancelled: Int, val flights: Int, val activeFlights: Int)

@Entity(tableName = "airports")
data class AirportEntity(@PrimaryKey val code: String, val name: String, val city: String, val country: String,
                         val timezone: String = "Asia/Ho_Chi_Minh", val isActive: Boolean = true)

@Entity(tableName = "airlines")
data class AirlineEntity(@PrimaryKey val code: String, val name: String, val country: String,
                         val aircraft: String, val carryOnKg: Int, val isActive: Boolean = true)

@Entity(tableName = "routes", indices = [Index(value = ["fromCode", "toCode"], unique = true), Index("toCode")], foreignKeys = [
    ForeignKey(entity = AirportEntity::class, parentColumns = ["code"], childColumns = ["fromCode"], onDelete = ForeignKey.RESTRICT),
    ForeignKey(entity = AirportEntity::class, parentColumns = ["code"], childColumns = ["toCode"], onDelete = ForeignKey.RESTRICT)
])
data class RouteEntity(@PrimaryKey(autoGenerate = true) val id: Long = 0, val fromCode: String, val toCode: String,
                       val durationMinutes: Int, val distanceKm: Int = 0, val isActive: Boolean = true)

@Entity(tableName = "managed_flights", indices = [Index(value = ["flightNumber", "departure"], unique = true),
    Index("routeId"), Index("airlineCode"), Index("status")], foreignKeys = [
    ForeignKey(entity = AirlineEntity::class, parentColumns = ["code"], childColumns = ["airlineCode"], onDelete = ForeignKey.RESTRICT),
    ForeignKey(entity = RouteEntity::class, parentColumns = ["id"], childColumns = ["routeId"], onDelete = ForeignKey.RESTRICT)
])
data class ManagedFlight(@PrimaryKey(autoGenerate = true) val id: Long = 0, val flightNumber: String, val airlineCode: String,
                         val routeId: Long, val departure: String, val arrival: String, val price: Long,
                         val totalSeats: Int, val status: String = "ACTIVE") {
    companion object {
        const val ACTIVE = "ACTIVE"
        const val INACTIVE = "INACTIVE"
    }
}

@Entity(tableName = "activity_logs", indices = [Index("actorId"), Index("createdAt"), Index(value = ["targetType", "targetId"])], foreignKeys = [
    ForeignKey(entity = Account::class, parentColumns = ["id"], childColumns = ["actorId"], onDelete = ForeignKey.SET_NULL)
])
data class ActivityLog(@PrimaryKey(autoGenerate = true) val id: Long = 0, val actorId: Long?, val actorName: String,
                       val actorRole: String, val action: String, val targetType: String, val targetId: String,
                       val createdAt: Long, val summary: String)

data class AdminFlightRow(val id: Long, val flightNumber: String, val airlineCode: String, val airlineName: String,
                          val routeId: Long, val fromCode: String, val toCode: String, val departure: String,
                          val arrival: String, val price: Long, val totalSeats: Int, val status: String)

@Entity(tableName = "accounts", indices = [Index(value = ["email"], unique = true), Index(value = ["phone"], unique = true)])
data class Account(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val email: String,
    val phone: String,
    val secret: String,
    val birth: String = "",
    val gender: String = "Khác",
    val nationality: String = "Việt Nam",
    val avatar: String = "",
    @ColumnInfo(defaultValue = "'USER'") val role: String = AccountRole.USER,
    @ColumnInfo(defaultValue = "1") val isActive: Boolean = true
) {
    val contact get() = Contact(name, email, phone)
}

@Entity(tableName = "passengers", indices = [Index("owner")], foreignKeys = [ForeignKey(
    entity = Account::class, parentColumns = ["id"], childColumns = ["owner"], onDelete = ForeignKey.CASCADE
)])
data class Passenger(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val owner: Long,
    val name: String,
    val birth: String,
    val gender: String,
    val nationality: String,
    val documentType: String,
    val document: String
) {
    val person get() = Person(name, birth, gender, nationality, documentType, document)
}

@Entity(tableName = "bookings", indices = [Index("owner"), Index(value = ["attempt"], unique = true)], foreignKeys = [ForeignKey(
    entity = Account::class, parentColumns = ["id"], childColumns = ["owner"], onDelete = ForeignKey.CASCADE
)])
data class Booking(
    @PrimaryKey val code: String,
    val owner: Long,
    val attempt: String,
    val status: String,
    val createdAt: Long,
    val payload: String
) {
    companion object {
        const val PENDING = "PENDING"
        const val CONFIRMED = "CONFIRMED"
        const val CANCELLED = "CANCELLED"
        const val REFUNDED = "REFUNDED"
    }
}

@Entity(tableName = "alerts", indices = [Index("owner")], foreignKeys = [ForeignKey(
    entity = Account::class, parentColumns = ["id"], childColumns = ["owner"], onDelete = ForeignKey.CASCADE
)])
data class Alert(
    @PrimaryKey val id: String,
    val owner: Long,
    val type: String,
    val title: String,
    val message: String,
    val time: Long,
    val bookingCode: String? = null,
    val coupon: String? = null
)

@Dao
interface SkyDao {
    @Query("SELECT id, name, email, phone, role, isActive FROM accounts ORDER BY id")
    fun watchAdminAccounts(): Flow<List<AdminAccount>>
    @Query("SELECT id, name, email, phone, role, isActive FROM accounts WHERE name LIKE '%' || :query || '%' COLLATE NOCASE OR email LIKE '%' || :query || '%' COLLATE NOCASE ORDER BY id")
    fun searchAdminAccounts(query: String): Flow<List<AdminAccount>>
    @Query("SELECT id, name, email, phone, role, isActive FROM accounts WHERE (:role IS NULL OR role = :role) AND (name LIKE '%' || :query || '%' COLLATE NOCASE OR email LIKE '%' || :query || '%' COLLATE NOCASE OR phone LIKE '%' || :query || '%' COLLATE NOCASE) ORDER BY id")
    fun filterAdminAccounts(query: String, role: String?): Flow<List<AdminAccount>>
    @Query("SELECT COUNT(*) FROM accounts") fun watchAccountCount(): Flow<Int>
    @Query("SELECT COUNT(*) FROM accounts WHERE role = :role") suspend fun countRole(role: String): Int
    @Query("SELECT COUNT(*) FROM accounts WHERE role = :role") fun watchRoleCount(role: String): Flow<Int>
    @Query("SELECT COUNT(*) FROM bookings") fun watchBookingCount(): Flow<Int>
    @Query("SELECT COUNT(*) FROM bookings WHERE status = :status") fun watchBookingCountByStatus(status: String): Flow<Int>
    @Query("SELECT COUNT(*) FROM managed_flights") fun watchFlightCount(): Flow<Int>
    @Query("SELECT COUNT(*) FROM managed_flights WHERE status = 'ACTIVE'") fun watchActiveFlightCount(): Flow<Int>
    @Query("SELECT (SELECT COUNT(*) FROM accounts) AS accounts, (SELECT COUNT(*) FROM accounts WHERE role='SUPER_ADMIN' AND isActive=1) AS superAdmins, (SELECT COUNT(*) FROM accounts WHERE role='ADMIN' AND isActive=1) AS admins, (SELECT COUNT(*) FROM accounts WHERE role='STAFF' AND isActive=1) AS staff, (SELECT COUNT(*) FROM bookings) AS bookings, (SELECT COUNT(*) FROM bookings WHERE status='CONFIRMED') AS confirmed, (SELECT COUNT(*) FROM bookings WHERE status='CANCELLED') AS cancelled, (SELECT COUNT(*) FROM managed_flights) AS flights, (SELECT COUNT(*) FROM managed_flights WHERE status='ACTIVE') AS activeFlights")
    fun watchAdminCounts(): Flow<AdminCounts>
    @Query("UPDATE accounts SET role = :role WHERE id = :id AND id != :protectedId")
    suspend fun updateRole(id: Long, role: String, protectedId: Long): Int
    @Query("UPDATE accounts SET role = :role WHERE id = :id") suspend fun setRole(id: Long, role: String): Int
    @Query("UPDATE accounts SET isActive = :active WHERE id = :id") suspend fun setAccountActive(id: Long, active: Boolean): Int
    @Query("SELECT * FROM accounts ORDER BY id") suspend fun allAccountsForAdmin(): List<Account>
    @Query("SELECT b.code, b.owner, a.name AS ownerName, a.email AS ownerEmail, b.status, b.createdAt, b.payload FROM bookings b INNER JOIN accounts a ON a.id = b.owner WHERE (:status IS NULL OR b.status = :status) AND b.code LIKE '%' || :code || '%' COLLATE NOCASE ORDER BY b.createdAt DESC")
    fun filterAllBookings(code: String, status: String?): Flow<List<AdminBooking>>
    @Query("SELECT * FROM bookings ORDER BY createdAt DESC") fun watchAllRawBookings(): Flow<List<Booking>>
    @Query("SELECT * FROM bookings ORDER BY createdAt DESC") suspend fun allRawBookings(): List<Booking>
    @Query("SELECT * FROM bookings WHERE code=:code") suspend fun bookingByCode(code: String): Booking?
    @Query("SELECT * FROM activity_logs ORDER BY createdAt DESC LIMIT :limit") fun watchActivityLogs(limit: Int): Flow<List<ActivityLog>>
    @Insert suspend fun addActivityLog(log: ActivityLog)

    @Query("SELECT * FROM airports WHERE (:query = '' OR code LIKE '%' || :query || '%' COLLATE NOCASE OR name LIKE '%' || :query || '%' COLLATE NOCASE OR city LIKE '%' || :query || '%' COLLATE NOCASE) ORDER BY city") fun watchAirports(query: String): Flow<List<AirportEntity>>
    @Query("SELECT * FROM airports WHERE isActive = 1 ORDER BY city") fun watchActiveAirports(): Flow<List<AirportEntity>>
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun insertAirport(row: AirportEntity)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun seedAirport(row: AirportEntity)
    @Update suspend fun updateAirport(row: AirportEntity)
    @Query("SELECT COUNT(*) FROM routes WHERE fromCode = :code OR toCode = :code") suspend fun routeCountForAirport(code: String): Int

    @Query("SELECT * FROM airlines WHERE (:query = '' OR code LIKE '%' || :query || '%' COLLATE NOCASE OR name LIKE '%' || :query || '%' COLLATE NOCASE) ORDER BY name") fun watchAirlines(query: String): Flow<List<AirlineEntity>>
    @Query("SELECT * FROM airlines WHERE isActive = 1 ORDER BY name") fun watchActiveAirlines(): Flow<List<AirlineEntity>>
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun insertAirline(row: AirlineEntity)
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun seedAirline(row: AirlineEntity)
    @Update suspend fun updateAirline(row: AirlineEntity)
    @Query("SELECT COUNT(*) FROM managed_flights WHERE airlineCode = :code") suspend fun flightCountForAirline(code: String): Int

    @Query("SELECT * FROM routes WHERE isActive = 1 ORDER BY fromCode, toCode") fun watchActiveRoutes(): Flow<List<RouteEntity>>
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun insertRoute(row: RouteEntity): Long
    @Insert(onConflict = OnConflictStrategy.IGNORE) suspend fun seedRoute(row: RouteEntity): Long
    @Update suspend fun updateRoute(row: RouteEntity)
    @Query("SELECT COUNT(*) FROM managed_flights WHERE routeId = :id") suspend fun flightCountForRoute(id: Long): Int

    @Query("SELECT f.id, f.flightNumber, f.airlineCode, a.name AS airlineName, f.routeId, r.fromCode, r.toCode, f.departure, f.arrival, f.price, f.totalSeats, f.status FROM managed_flights f JOIN airlines a ON a.code=f.airlineCode JOIN routes r ON r.id=f.routeId WHERE (:query = '' OR f.flightNumber LIKE '%' || :query || '%' COLLATE NOCASE OR f.airlineCode LIKE '%' || :query || '%' COLLATE NOCASE OR r.fromCode LIKE '%' || :query || '%' COLLATE NOCASE OR r.toCode LIKE '%' || :query || '%' COLLATE NOCASE) ORDER BY f.departure DESC") fun watchManagedFlights(query: String): Flow<List<AdminFlightRow>>
    @Query("SELECT * FROM managed_flights WHERE status = 'ACTIVE' AND routeId IN (SELECT id FROM routes WHERE fromCode=:from AND toCode=:to AND isActive=1) AND substr(departure,1,10)=:date AND departure > :after ORDER BY departure") fun watchAvailableManagedFlights(from: String, to: String, date: String, after: String): Flow<List<ManagedFlight>>
    @Insert(onConflict = OnConflictStrategy.ABORT) suspend fun insertManagedFlight(row: ManagedFlight)
    @Update suspend fun updateManagedFlight(row: ManagedFlight)
    @Query("SELECT * FROM managed_flights WHERE id=:id") suspend fun managedFlight(id: Long): ManagedFlight?
    @Query("SELECT * FROM routes WHERE id=:id") suspend fun route(id: Long): RouteEntity?
    @Query("SELECT * FROM airports WHERE code=:code") suspend fun airport(code: String): AirportEntity?
    @Query("SELECT * FROM routes WHERE fromCode=:from AND toCode=:to LIMIT 1") suspend fun findRoute(from: String, to: String): RouteEntity?
    @Query("SELECT * FROM airlines WHERE code=:code") suspend fun airline(code: String): AirlineEntity?
    @Query("SELECT COUNT(*) FROM managed_flights WHERE routeId=:routeId AND status='ACTIVE'") suspend fun activeScheduleCount(routeId: Long): Int
    @Query("SELECT * FROM accounts WHERE id = :id")
    fun watchAccount(id: Long): Flow<Account?>
    @Query("SELECT * FROM accounts WHERE id = :id")
    suspend fun account(id: Long): Account?
    @Query("SELECT * FROM accounts WHERE email = :email")
    suspend fun byEmail(email: String): Account?
    @Query("SELECT * FROM accounts WHERE phone = :phone")
    suspend fun byPhone(phone: String): Account?
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addAccount(account: Account): Long
    @Update(onConflict = OnConflictStrategy.IGNORE)
    suspend fun updateAccount(account: Account): Int

    @Query("SELECT * FROM passengers WHERE owner = :owner ORDER BY id")
    fun watchPassengers(owner: Long): Flow<List<Passenger>>
    @Query("SELECT * FROM passengers WHERE owner = :owner AND id = :id")
    suspend fun passenger(owner: Long, id: Long): Passenger?
    @Insert
    suspend fun addPassenger(passenger: Passenger)
    @Update
    suspend fun updatePassenger(passenger: Passenger)
    @Query("DELETE FROM passengers WHERE owner = :owner AND id = :id")
    suspend fun deletePassenger(owner: Long, id: Long)

    @Query("SELECT * FROM bookings WHERE owner = :owner ORDER BY createdAt DESC")
    fun watchBookings(owner: Long): Flow<List<Booking>>
    @Query("SELECT * FROM bookings WHERE owner = :owner AND code = :code")
    suspend fun booking(owner: Long, code: String): Booking?
    @Query("SELECT * FROM bookings WHERE owner = :owner AND code = :code")
    fun watchBooking(owner: Long, code: String): Flow<Booking?>
    @Query("""SELECT * FROM bookings WHERE status IN ('PENDING', 'CONFIRMED')""")
    suspend fun activeBookings(): List<Booking>
    @Query("SELECT * FROM bookings WHERE attempt = :attempt")
    suspend fun fromAttempt(attempt: String): Booking?
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addBooking(booking: Booking): Long
    @Update
    suspend fun updateBooking(booking: Booking)

    @Query("SELECT * FROM alerts WHERE owner = :owner ORDER BY time DESC")
    fun watchAlerts(owner: Long): Flow<List<Alert>>
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addAlert(alert: Alert)
}

@Database(entities = [Account::class, Passenger::class, Booking::class, Alert::class, AirportEntity::class, AirlineEntity::class,
    RouteEntity::class, ManagedFlight::class, ActivityLog::class], version = 3, exportSchema = true)
abstract class SkyDatabase : RoomDatabase() {
    abstract fun dao(): SkyDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val orphans = listOf("passengers", "bookings", "alerts").sumOf { table ->
                    db.query("SELECT COUNT(*) FROM `$table` c LEFT JOIN accounts a ON a.id = c.owner WHERE a.id IS NULL").use { c ->
                        c.moveToFirst(); c.getLong(0)
                    }
                }
                check(orphans == 0L) { "SkyTrip migration 1->2 stopped safely: $orphans orphan rows reference missing accounts; no data was deleted." }
                db.execSQL("ALTER TABLE accounts ADD COLUMN role TEXT NOT NULL DEFAULT 'USER'")
                db.execSQL("UPDATE accounts SET role = 'ADMIN' WHERE lower(email) = 'demo@skytrip.vn'")
                db.execSQL("CREATE TABLE passengers_new (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, owner INTEGER NOT NULL, name TEXT NOT NULL, birth TEXT NOT NULL, gender TEXT NOT NULL, nationality TEXT NOT NULL, documentType TEXT NOT NULL, document TEXT NOT NULL, FOREIGN KEY(owner) REFERENCES accounts(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
                db.execSQL("INSERT INTO passengers_new SELECT id, owner, name, birth, gender, nationality, documentType, document FROM passengers")
                db.execSQL("DROP TABLE passengers")
                db.execSQL("ALTER TABLE passengers_new RENAME TO passengers")
                db.execSQL("CREATE INDEX index_passengers_owner ON passengers(owner)")
                db.execSQL("CREATE TABLE bookings_new (code TEXT NOT NULL PRIMARY KEY, owner INTEGER NOT NULL, attempt TEXT NOT NULL, status TEXT NOT NULL, createdAt INTEGER NOT NULL, payload TEXT NOT NULL, FOREIGN KEY(owner) REFERENCES accounts(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
                db.execSQL("INSERT INTO bookings_new SELECT code, owner, attempt, status, createdAt, payload FROM bookings")
                db.execSQL("DROP TABLE bookings")
                db.execSQL("ALTER TABLE bookings_new RENAME TO bookings")
                db.execSQL("CREATE INDEX index_bookings_owner ON bookings(owner)")
                db.execSQL("CREATE UNIQUE INDEX index_bookings_attempt ON bookings(attempt)")
                db.execSQL("CREATE TABLE alerts_new (id TEXT NOT NULL PRIMARY KEY, owner INTEGER NOT NULL, type TEXT NOT NULL, title TEXT NOT NULL, message TEXT NOT NULL, time INTEGER NOT NULL, bookingCode TEXT, coupon TEXT, FOREIGN KEY(owner) REFERENCES accounts(id) ON UPDATE NO ACTION ON DELETE CASCADE)")
                db.execSQL("INSERT INTO alerts_new SELECT id, owner, type, title, message, time, bookingCode, coupon FROM alerts")
                db.execSQL("DROP TABLE alerts")
                db.execSQL("ALTER TABLE alerts_new RENAME TO alerts")
                db.execSQL("CREATE INDEX index_alerts_owner ON alerts(owner)")
            }
        }
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE accounts ADD COLUMN isActive INTEGER NOT NULL DEFAULT 1")
                db.execSQL("UPDATE accounts SET role = 'SUPER_ADMIN' WHERE lower(email) = 'demo@skytrip.vn'")
                db.execSQL("CREATE TABLE IF NOT EXISTS airports (code TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, city TEXT NOT NULL, country TEXT NOT NULL, timezone TEXT NOT NULL, isActive INTEGER NOT NULL)")
                db.execSQL("CREATE TABLE IF NOT EXISTS airlines (code TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, country TEXT NOT NULL, aircraft TEXT NOT NULL, carryOnKg INTEGER NOT NULL, isActive INTEGER NOT NULL)")
                listOf(
                    "DAD|Sân bay Quốc tế Đà Nẵng|Đà Nẵng|VN", "HAN|Sân bay Quốc tế Nội Bài|Hà Nội|VN",
                    "SGN|Sân bay Quốc tế Tân Sơn Nhất|TP. Hồ Chí Minh|VN", "PQC|Sân bay Quốc tế Phú Quốc|Phú Quốc|VN",
                    "CXR|Sân bay Quốc tế Cam Ranh|Nha Trang|VN", "BKK|Sân bay Quốc tế Suvarnabhumi|Bangkok|TH",
                    "SIN|Sân bay Quốc tế Changi|Singapore|SG"
                ).forEach { value ->
                    val (code, name, city, country) = value.split('|')
                    db.execSQL("INSERT OR IGNORE INTO airports VALUES ('$code','$name','$city','$country','Asia/Ho_Chi_Minh',1)")
                }
                listOf("VN|Vietnam Airlines|VN|Airbus A321|12", "VJ|Vietjet Air|VN|Airbus A320|7", "QH|Bamboo Airways|VN|Airbus A321|7")
                    .forEach { value -> val (code, name, country, aircraft, carry) = value.split('|'); db.execSQL("INSERT OR IGNORE INTO airlines VALUES ('$code','$name','$country','$aircraft',$carry,1)") }
                db.execSQL("CREATE TABLE routes (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, fromCode TEXT NOT NULL, toCode TEXT NOT NULL, durationMinutes INTEGER NOT NULL, distanceKm INTEGER NOT NULL, isActive INTEGER NOT NULL, FOREIGN KEY(fromCode) REFERENCES airports(code) ON UPDATE NO ACTION ON DELETE RESTRICT, FOREIGN KEY(toCode) REFERENCES airports(code) ON UPDATE NO ACTION ON DELETE RESTRICT)")
                db.execSQL("CREATE UNIQUE INDEX index_routes_fromCode_toCode ON routes(fromCode,toCode)")
                db.execSQL("CREATE INDEX index_routes_toCode ON routes(toCode)")
                db.execSQL("CREATE TABLE managed_flights (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, flightNumber TEXT NOT NULL, airlineCode TEXT NOT NULL, routeId INTEGER NOT NULL, departure TEXT NOT NULL, arrival TEXT NOT NULL, price INTEGER NOT NULL, totalSeats INTEGER NOT NULL, status TEXT NOT NULL, FOREIGN KEY(airlineCode) REFERENCES airlines(code) ON UPDATE NO ACTION ON DELETE RESTRICT, FOREIGN KEY(routeId) REFERENCES routes(id) ON UPDATE NO ACTION ON DELETE RESTRICT)")
                db.execSQL("CREATE INDEX index_managed_flights_routeId ON managed_flights(routeId)")
                db.execSQL("CREATE INDEX index_managed_flights_airlineCode ON managed_flights(airlineCode)")
                db.execSQL("CREATE INDEX index_managed_flights_status ON managed_flights(status)")
                db.execSQL("CREATE UNIQUE INDEX index_managed_flights_flightNumber_departure ON managed_flights(flightNumber,departure)")
                db.execSQL("CREATE TABLE activity_logs (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, actorId INTEGER, actorName TEXT NOT NULL, actorRole TEXT NOT NULL, action TEXT NOT NULL, targetType TEXT NOT NULL, targetId TEXT NOT NULL, createdAt INTEGER NOT NULL, summary TEXT NOT NULL, FOREIGN KEY(actorId) REFERENCES accounts(id) ON UPDATE NO ACTION ON DELETE SET NULL)")
                db.execSQL("CREATE INDEX index_activity_logs_actorId ON activity_logs(actorId)")
                db.execSQL("CREATE INDEX index_activity_logs_createdAt ON activity_logs(createdAt)")
                db.execSQL("CREATE INDEX index_activity_logs_targetType_targetId ON activity_logs(targetType,targetId)")
            }
        }
    }
}
