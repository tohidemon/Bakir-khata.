package com.bakirkhata.app

import android.app.DatePickerDialog
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Phone
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs

// ==================== রঙ ও থিম ====================
private val DeepGreen = Color(0xFF1B5E20)
private val PrimaryGreen = Color(0xFF2E7D32)
private val SoftGreenBg = Color(0xFFE8F5E9)
private val ScreenBg = Color(0xFFF6FAF6)
private val PureWhite = Color(0xFFFFFFFF)
private val TextDark = Color(0xFF1A1C1A)
private val TextMuted = Color(0xFF556055)
private val DueRed = Color(0xFFC62828)
private val DueRedSoft = Color(0xFFFFEBEE)

private val BakirKhataColorScheme = lightColorScheme(
    primary = DeepGreen,
    onPrimary = PureWhite,
    primaryContainer = SoftGreenBg,
    onPrimaryContainer = DeepGreen,
    secondary = PrimaryGreen,
    onSecondary = PureWhite,
    background = ScreenBg,
    onBackground = TextDark,
    surface = PureWhite,
    onSurface = TextDark,
    surfaceVariant = SoftGreenBg,
    onSurfaceVariant = TextDark
)

// ==================== ডেটা মডেল ====================
enum class TransactionType(val dbValue: String) {
    CREDIT("CREDIT"),
    PAYMENT("PAYMENT");

    companion object {
        fun fromDb(value: String): TransactionType =
            if (value == PAYMENT.dbValue) PAYMENT else CREDIT
    }
}

data class Customer(
    val id: Long,
    val name: String,
    val phone: String,
    val totalDue: Long,
    val createdAt: Long
)

data class Transaction(
    val id: Long,
    val customerId: Long,
    val type: TransactionType,
    val amount: Long,
    val dateMillis: Long,
    val note: String,
    val createdAt: Long
)

data class DashboardSummary(
    val totalDue: Long,
    val todayCredit: Long,
    val todayPayment: Long
)

// ==================== বাংলা ফরম্যাট ও হোয়াটসঅ্যাপ ====================
object BanglaFormat {
    private val banglaDigits = charArrayOf('০', '১', '২', '৩', '৪', '৫', '৬', '৭', '৮', '৯')
    private val banglaMonths = arrayOf(
        "জানুয়ারি", "ফেব্রুয়ারি", "মার্চ", "এপ্রিল", "মে", "জুন",
        "জুলাই", "আগস্ট", "সেপ্টেম্বর", "অক্টোবর", "নভেম্বর", "ডিসেম্বর"
    )

    fun toBanglaDigits(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            if (ch in '0'..'9') sb.append(banglaDigits[ch - '0']) else sb.append(ch)
        }
        return sb.toString()
    }

    fun toEnglishDigits(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            val idx = banglaDigits.indexOf(ch)
            if (idx >= 0) sb.append(('0'.code + idx).toChar()) else sb.append(ch)
        }
        return sb.toString()
    }

    fun formatTaka(amount: Long): String {
        val prefix = if (amount < 0) "-৳ " else "৳ "
        val numStr = abs(amount).toString()
        val grouped = if (numStr.length <= 3) {
            numStr
        } else {
            val lastThree = numStr.takeLast(3)
            val rest = numStr.dropLast(3)
            val restGrouped = rest.reversed().chunked(2).joinToString(",").reversed()
            "$restGrouped,$lastThree"
        }
        return prefix + toBanglaDigits(grouped)
    }

    fun formatDate(millis: Long): String {
        val cal = Calendar.getInstance().apply { timeInMillis = millis }
        val day = toBanglaDigits(cal.get(Calendar.DAY_OF_MONTH).toString())
        val month = banglaMonths[cal.get(Calendar.MONTH)]
        val year = toBanglaDigits(cal.get(Calendar.YEAR).toString())
        return "$day $month, $year"
    }

    fun startOfTodayMillis(): Long = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis

    fun endOfTodayMillis(): Long = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 23); set(Calendar.MINUTE, 59)
        set(Calendar.SECOND, 59); set(Calendar.MILLISECOND, 999)
    }.timeInMillis

    private fun normalizeBdPhone(rawPhone: String): String {
        val digitsOnly = toEnglishDigits(rawPhone).filter { it.isDigit() }
        return when {
            digitsOnly.startsWith("880") -> digitsOnly
            digitsOnly.startsWith("0") && digitsOnly.length == 11 -> "88$digitsOnly"
            digitsOnly.length == 10 && digitsOnly.startsWith("1") -> "880$digitsOnly"
            else -> digitsOnly
        }
    }

    fun openWhatsAppReminder(context: Context, customer: Customer) {
        if (customer.totalDue <= 0L) {
            Toast.makeText(context, "এই ক্রেতার কোনো বাকি নেই", Toast.LENGTH_SHORT).show()
            return
        }
        val formattedPhone = normalizeBdPhone(customer.phone)
        if (formattedPhone.length < 10) {
            Toast.makeText(context, "সঠিক মোবাইল নম্বর নেই", Toast.LENGTH_SHORT).show()
            return
        }
        val dueText = formatTaka(customer.totalDue)
        val message = "আসসালামু আলাইকুম ${customer.name} ভাই/আপা, আশা করি ভালো আছেন। " +
            "আপনার কাছে আমার দোকানের মোট $dueText বাকি আছে। " +
            "সুবিধামতো টাকা পরিশোধ করে দিলে উপকৃত হবো। ধন্যবাদ।"

        val url = "https://wa.me/$formattedPhone?text=${Uri.encode(message)}"
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        try {
            context.startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(
                context,
                "হোয়াটসঅ্যাপ খোলা যায়নি। ফোনে হোয়াটসঅ্যাপ আছে কিনা দেখুন।",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    fun dialPhone(context: Context, phone: String) {
        val clean = toEnglishDigits(phone).filter { it.isDigit() || it == '+' }
        try {
            context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$clean")))
        } catch (_: Exception) {
            Toast.makeText(context, "কল করা যাচ্ছে না", Toast.LENGTH_SHORT).show()
        }
    }
}

// ==================== লোকাল SQLite ডাটাবেস ====================
class DatabaseHelper(context: Context) : SQLiteOpenHelper(context, "bakir_khata.db", null, 1) {

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE customers (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL,
                phone TEXT NOT NULL,
                created_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE transactions (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                customer_id INTEGER NOT NULL,
                type TEXT NOT NULL,
                amount INTEGER NOT NULL,
                date_millis INTEGER NOT NULL,
                note TEXT NOT NULL,
                created_at INTEGER NOT NULL,
                FOREIGN KEY(customer_id) REFERENCES customers(id) ON DELETE CASCADE
            )
            """.trimIndent()
        )
        seedSampleData(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        db.execSQL("DROP TABLE IF EXISTS transactions")
        db.execSQL("DROP TABLE IF EXISTS customers")
        onCreate(db)
    }

    private fun seedSampleData(db: SQLiteDatabase) {
        val now = System.currentTimeMillis()
        val oneDay = 24L * 60L * 60L * 1000L

        fun insertCust(name: String, phone: String): Long {
            val cv = ContentValues().apply {
                put("name", name)
                put("phone", phone)
                put("created_at", now)
            }
            return db.insert("customers", null, cv)
        }

        fun insertTx(custId: Long, type: TransactionType, amount: Long, dateMillis: Long, note: String) {
            val cv = ContentValues().apply {
                put("customer_id", custId)
                put("type", type.dbValue)
                put("amount", amount)
                put("date_millis", dateMillis)
                put("note", note)
                put("created_at", dateMillis)
            }
            db.insert("transactions", null, cv)
        }

        val c1 = insertCust("আব্দুল করিম", "01711223344")
        insertTx(c1, TransactionType.CREDIT, 2500, now - 5 * oneDay, "চাল, ডাল ও তেল")
        insertTx(c1, TransactionType.PAYMENT, 500, now - 2 * oneDay, "নগদ জমা")
        insertTx(c1, TransactionType.CREDIT, 450, now, "সাবান ও চিনি")

        val c2 = insertCust("রফিকুল ইসলাম", "01819334455")
        insertTx(c2, TransactionType.CREDIT, 1800, now - 3 * oneDay, "মুদি বাজার")
        insertTx(c2, TransactionType.PAYMENT, 600, now, "আংশিক পরিশোধ")

        val c3 = insertCust("মোঃ সাইফুল হক", "01912445566")
        insertTx(c3, TransactionType.CREDIT, 3200, now - 7 * oneDay, "মাসের বাজার")
        insertTx(c3, TransactionType.PAYMENT, 200, now - 4 * oneDay, "নগদ দিয়েছেন")

        val c4 = insertCust("জহিরুল ইসলাম", "01611556677")
        insertTx(c4, TransactionType.CREDIT, 950, now - 2 * oneDay, "আটা ও লবণ")
        insertTx(c4, TransactionType.CREDIT, 250, now, "চা পাতা ও বিস্কুট")

        val c5 = insertCust("নাসির উদ্দিন", "01552667788")
        insertTx(c5, TransactionType.CREDIT, 700, now - 1 * oneDay, "দোকানের মাল")
        insertTx(c5, TransactionType.PAYMENT, 700, now, "পুরো টাকা পরিশোধ")
    }

    fun getAllCustomers(searchQuery: String = ""): List<Customer> {
        val list = mutableListOf<Customer>()
        val trimmed = searchQuery.trim()
        val phoneQ = BanglaFormat.toEnglishDigits(trimmed)
        val where = if (trimmed.isEmpty()) "" else "WHERE c.name LIKE ? OR c.phone LIKE ?"
        val args = if (trimmed.isEmpty()) emptyArray() else arrayOf("%$trimmed%", "%$phoneQ%")

        val sql = """
            SELECT c.id, c.name, c.phone, c.created_at,
                   COALESCE(SUM(CASE WHEN t.type = 'CREDIT' THEN t.amount ELSE -t.amount END), 0) AS total_due
            FROM customers c
            LEFT JOIN transactions t ON c.id = t.customer_id
            $where
            GROUP BY c.id
            ORDER BY total_due DESC, c.name ASC
        """.trimIndent()

        readableDatabase.rawQuery(sql, args).use { cursor ->
            while (cursor.moveToNext()) {
                list.add(
                    Customer(
                        id = cursor.getLong(0),
                        name = cursor.getString(1),
                        phone = cursor.getString(2),
                        createdAt = cursor.getLong(3),
                        totalDue = cursor.getLong(4)
                    )
                )
            }
        }
        return list
    }

    fun getCustomerById(customerId: Long): Customer? {
        val sql = """
            SELECT c.id, c.name, c.phone, c.created_at,
                   COALESCE(SUM(CASE WHEN t.type = 'CREDIT' THEN t.amount ELSE -t.amount END), 0) AS total_due
            FROM customers c
            LEFT JOIN transactions t ON c.id = t.customer_id
            WHERE c.id = ?
            GROUP BY c.id
        """.trimIndent()
        readableDatabase.rawQuery(sql, arrayOf(customerId.toString())).use { cursor ->
            if (cursor.moveToFirst()) {
                return Customer(
                    id = cursor.getLong(0),
                    name = cursor.getString(1),
                    phone = cursor.getString(2),
                    createdAt = cursor.getLong(3),
                    totalDue = cursor.getLong(4)
                )
            }
        }
        return null
    }

    fun getDashboardSummary(): DashboardSummary {
        val start = BanglaFormat.startOfTodayMillis().toString()
        val end = BanglaFormat.endOfTodayMillis().toString()
        var totalDue = 0L
        var todayCredit = 0L
        var todayPayment = 0L
        readableDatabase.rawQuery(
            """
            SELECT
                COALESCE(SUM(CASE WHEN type = 'CREDIT' THEN amount ELSE -amount END), 0),
                COALESCE(SUM(CASE WHEN type = 'CREDIT' AND date_millis BETWEEN ? AND ? THEN amount ELSE 0 END), 0),
                COALESCE(SUM(CASE WHEN type = 'PAYMENT' AND date_millis BETWEEN ? AND ? THEN amount ELSE 0 END), 0)
            FROM transactions
            """.trimIndent(),
            arrayOf(start, end, start, end)
        ).use { cursor ->
            if (cursor.moveToFirst()) {
                totalDue = cursor.getLong(0)
                todayCredit = cursor.getLong(1)
                todayPayment = cursor.getLong(2)
            }
        }
        return DashboardSummary(totalDue, todayCredit, todayPayment)
    }

    fun getTransactionsForCustomer(customerId: Long): List<Transaction> {
        val list = mutableListOf<Transaction>()
        readableDatabase.rawQuery(
            """
            SELECT id, customer_id, type, amount, date_millis, note, created_at
            FROM transactions WHERE customer_id = ?
            ORDER BY date_millis DESC, id DESC
            """.trimIndent(),
            arrayOf(customerId.toString())
        ).use { cursor ->
            while (cursor.moveToNext()) {
                list.add(
                    Transaction(
                        id = cursor.getLong(0),
                        customerId = cursor.getLong(1),
                        type = TransactionType.fromDb(cursor.getString(2)),
                        amount = cursor.getLong(3),
                        dateMillis = cursor.getLong(4),
                        note = cursor.getString(5),
                        createdAt = cursor.getLong(6)
                    )
                )
            }
        }
        return list
    }

    fun addCustomer(name: String, phone: String): Long {
        val cv = ContentValues().apply {
            put("name", name.trim())
            put("phone", BanglaFormat.toEnglishDigits(phone.trim()))
            put("created_at", System.currentTimeMillis())
        }
        return writableDatabase.insert("customers", null, cv)
    }

    fun deleteCustomer(customerId: Long) {
        writableDatabase.delete("customers", "id = ?", arrayOf(customerId.toString()))
    }

    fun addTransaction(customerId: Long, type: TransactionType, amount: Long, dateMillis: Long, note: String): Long {
        val cv = ContentValues().apply {
            put("customer_id", customerId)
            put("type", type.dbValue)
            put("amount", amount)
            put("date_millis", dateMillis)
            put("note", note.trim())
            put("created_at", System.currentTimeMillis())
        }
        return writableDatabase.insert("transactions", null, cv)
    }

    fun deleteTransaction(transactionId: Long) {
        writableDatabase.delete("transactions", "id = ?", arrayOf(transactionId.toString()))
    }

    fun exportToJson(): String {
        val root = JSONObject().apply {
            put("app", "bakir_khata")
            put("version", 1)
            put("exportedAt", System.currentTimeMillis())
        }
        val customersArray = JSONArray()
        readableDatabase.rawQuery("SELECT id, name, phone, created_at FROM customers", null).use { cCursor ->
            while (cCursor.moveToNext()) {
                val custId = cCursor.getLong(0)
                val custObj = JSONObject().apply {
                    put("id", custId)
                    put("name", cCursor.getString(1))
                    put("phone", cCursor.getString(2))
                    put("createdAt", cCursor.getLong(3))
                }
                val txArray = JSONArray()
                readableDatabase.rawQuery(
                    "SELECT id, type, amount, date_millis, note, created_at FROM transactions WHERE customer_id = ?",
                    arrayOf(custId.toString())
                ).use { tCursor ->
                    while (tCursor.moveToNext()) {
                        txArray.put(
                            JSONObject().apply {
                                put("id", tCursor.getLong(0))
                                put("type", tCursor.getString(1))
                                put("amount", tCursor.getLong(2))
                                put("dateMillis", tCursor.getLong(3))
                                put("note", tCursor.getString(4))
                                put("createdAt", tCursor.getLong(5))
                            }
                        )
                    }
                }
                custObj.put("transactions", txArray)
                customersArray.put(custObj)
            }
        }
        root.put("customers", customersArray)
        return root.toString(2)
    }

    fun importFromJson(jsonString: String) {
        val root = JSONObject(jsonString)
        if (root.optString("app") != "bakir_khata") throw IllegalArgumentException("ভুল ফাইল")
        val customersArray = root.getJSONArray("customers")

        val db = writableDatabase
        db.beginTransaction()
        try {
            db.delete("transactions", null, null)
            db.delete("customers", null, null)
            for (i in 0 until customersArray.length()) {
                val custObj = customersArray.getJSONObject(i)
                val custCv = ContentValues().apply {
                    put("name", custObj.getString("name"))
                    put("phone", custObj.getString("phone"))
                    put("created_at", custObj.optLong("createdAt", System.currentTimeMillis()))
                }
                val newCustId = db.insertOrThrow("customers", null, custCv)
                val txArray = custObj.optJSONArray("transactions") ?: JSONArray()
                for (j in 0 until txArray.length()) {
                    val txObj = txArray.getJSONObject(j)
                    val txCv = ContentValues().apply {
                        put("customer_id", newCustId)
                        put("type", txObj.getString("type"))
                        put("amount", txObj.getLong("amount"))
                        put("date_millis", txObj.getLong("dateMillis"))
                        put("note", txObj.optString("note", ""))
                        put("created_at", txObj.optLong("createdAt", System.currentTimeMillis()))
                    }
                    db.insertOrThrow("transactions", null, txCv)
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }
}

// ==================== মূল Activity ও UI ====================
class MainActivity : ComponentActivity() {
    private lateinit var dbHelper: DatabaseHelper

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        dbHelper = DatabaseHelper(this)
        setContent {
            MaterialTheme(colorScheme = BakirKhataColorScheme) {
                BakirKhataApp(db = dbHelper)
            }
        }
    }
}

@Composable
fun BakirKhataApp(db: DatabaseHelper) {
    val context = LocalContext.current
    var refreshTick by remember { mutableIntStateOf(0) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedCustomerId by remember { mutableStateOf<Long?>(null) }
    var showAddCustomerDialog by remember { mutableStateOf(false) }
    var showBackupDialog by remember { mutableStateOf(false) }
    var pendingRestoreJson by remember { mutableStateOf<String?>(null) }

    val summary by remember(refreshTick) { mutableStateOf(db.getDashboardSummary()) }
    val customers by remember(refreshTick, searchQuery) { mutableStateOf(db.getAllCustomers(searchQuery)) }

    val createBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            try {
                context.contentResolver.openOutputStream(uri)?.use {
                    it.write(db.exportToJson().toByteArray(Charsets.UTF_8))
                }
                Toast.makeText(context, "ব্যাকআপ সফলভাবে সেভ হয়েছে", Toast.LENGTH_LONG).show()
            } catch (_: Exception) {
                Toast.makeText(context, "ব্যাকআপ সেভ করতে সমস্যা হয়েছে", Toast.LENGTH_LONG).show()
            }
        }
    }

    val openRestoreLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            try {
                val content = context.contentResolver.openInputStream(uri)?.use {
                    it.bufferedReader(Charsets.UTF_8).readText()
                }
                if (!content.isNullOrBlank()) pendingRestoreJson = content
            } catch (_: Exception) {
                Toast.makeText(context, "ফাইল পড়তে সমস্যা হয়েছে", Toast.LENGTH_LONG).show()
            }
        }
    }

    if (selectedCustomerId == null) {
        HomeScreen(
            summary = summary,
            customers = customers,
            searchQuery = searchQuery,
            onSearchChange = { searchQuery = it },
            onCustomerClick = { selectedCustomerId = it.id },
            onAddCustomerClick = { showAddCustomerDialog = true },
            onBackupClick = { showBackupDialog = true }
        )
    } else {
        BackHandler { selectedCustomerId = null }
        val currentId = selectedCustomerId!!
        val customer = remember(currentId, refreshTick) { db.getCustomerById(currentId) }
        val transactions = remember(currentId, refreshTick) { db.getTransactionsForCustomer(currentId) }
        if (customer == null) {
            selectedCustomerId = null
        } else {
            CustomerDetailScreen(
                customer = customer,
                transactions = transactions,
                onBack = { selectedCustomerId = null },
                onAddTransaction = { type, amount, dateMillis, note ->
                    db.addTransaction(customer.id, type, amount, dateMillis, note)
                    refreshTick++
                },
                onDeleteTransaction = { txId ->
                    db.deleteTransaction(txId)
                    refreshTick++
                },
                onDeleteCustomer = {
                    db.deleteCustomer(customer.id)
                    selectedCustomerId = null
                    refreshTick++
                }
            )
        }
    }

    if (showAddCustomerDialog) {
        AddCustomerDialog(
            onDismiss = { showAddCustomerDialog = false },
            onSave = { name, phone ->
                db.addCustomer(name, phone)
                refreshTick++
                showAddCustomerDialog = false
                Toast.makeText(context, "নতুন ক্রেতা যোগ হয়েছে", Toast.LENGTH_SHORT).show()
            }
        )
    }

    if (showBackupDialog) {
        BackupRestoreDialog(
            onDismiss = { showBackupDialog = false },
            onBackup = {
                showBackupDialog = false
                val dateTag = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                createBackupLauncher.launch("bakir_khata_$dateTag.json")
            },
            onRestore = {
                showBackupDialog = false
                openRestoreLauncher.launch(arrayOf("application/json", "*/*"))
            }
        )
    }

    if (pendingRestoreJson != null) {
        AlertDialog(
            onDismissRequest = { pendingRestoreJson = null },
            title = { Text("রিস্টোর নিশ্চিত করুন", fontWeight = FontWeight.Bold, fontSize = 20.sp) },
            text = {
                Text(
                    "ব্যাকআপ ফাইল থেকে তথ্য আনলে ফোনের বর্তমান সব হিসাব মুছে নতুন হিসাব বসবে। আপনি কি নিশ্চিত?",
                    fontSize = 16.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        try {
                            db.importFromJson(pendingRestoreJson!!)
                            refreshTick++
                            selectedCustomerId = null
                            Toast.makeText(context, "সব তথ্য সফলভাবে ফিরে এসেছে", Toast.LENGTH_LONG).show()
                        } catch (_: Exception) {
                            Toast.makeText(context, "সঠিক ব্যাকআপ ফাইল নয়", Toast.LENGTH_LONG).show()
                        } finally {
                            pendingRestoreJson = null
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = DeepGreen)
                ) { Text("হ্যাঁ, রিস্টোর করুন", fontSize = 16.sp) }
            },
            dismissButton = {
                OutlinedButton(onClick = { pendingRestoreJson = null }) {
                    Text("বাতিল", fontSize = 16.sp)
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeScreen(
    summary: DashboardSummary,
    customers: List<Customer>,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    onCustomerClick: (Customer) -> Unit,
    onAddCustomerClick: () -> Unit,
    onBackupClick: () -> Unit
) {
    Scaffold(
        containerColor = ScreenBg,
        topBar = {
            TopAppBar(
                title = { Text("বাকির খাতা", fontWeight = FontWeight.Bold, fontSize = 24.sp) },
                actions = {
                    OutlinedButton(
                        onClick = onBackupClick,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = PureWhite),
                        border = BorderStroke(1.dp, PureWhite.copy(alpha = 0.7f)),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.padding(end = 8.dp)
                    ) { Text("ব্যাকআপ", fontSize = 15.sp, fontWeight = FontWeight.SemiBold) }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = DeepGreen, titleContentColor = PureWhite)
            )
        },
        bottomBar = {
            Surface(color = PureWhite, shadowElevation = 8.dp) {
                Button(
                    onClick = onAddCustomerClick,
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                        .height(58.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = DeepGreen)
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(26.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("নতুন ক্রেতা যোগ করুন", fontSize = 19.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 14.dp)
        ) {
            Spacer(Modifier.height(12.dp))
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = PureWhite),
                border = BorderStroke(1.5.dp, PrimaryGreen.copy(alpha = 0.35f)),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("মোট বাকি পাবো", fontSize = 16.sp, color = TextMuted, fontWeight = FontWeight.Medium)
                    Text(
                        BanglaFormat.formatTaka(summary.totalDue),
                        fontSize = 32.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = DeepGreen
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        SummaryMiniBox("আজকের বাকি", summary.todayCredit, DueRedSoft, DueRed, Modifier.weight(1f))
                        SummaryMiniBox("আজকের আদায়", summary.todayPayment, SoftGreenBg, DeepGreen, Modifier.weight(1f))
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchChange,
                placeholder = { Text("নাম বা মোবাইল নম্বর দিয়ে খুঁজুন...", fontSize = 16.sp) },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, tint = DeepGreen) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { onSearchChange("") }) {
                            Icon(Icons.Default.Close, contentDescription = "মুছুন")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = PureWhite,
                    unfocusedContainerColor = PureWhite,
                    focusedBorderColor = DeepGreen,
                    unfocusedBorderColor = PrimaryGreen.copy(alpha = 0.4f)
                ),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(10.dp))
            Text(
                "ক্রেতার তালিকা (${BanglaFormat.toBanglaDigits(customers.size.toString())} জন)",
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = TextMuted,
                modifier = Modifier.padding(vertical = 4.dp)
            )

            if (customers.isEmpty()) {
                Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    Text(
                        if (searchQuery.isBlank()) "এখনো কোনো ক্রেতা যোগ করা হয়নি" else "কোনো ক্রেতা পাওয়া যায়নি",
                        fontSize = 18.sp,
                        color = TextMuted
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 12.dp)
                ) {
                    items(customers, key = { it.id }) { customer ->
                        CustomerRowCard(customer = customer, onClick = { onCustomerClick(customer) })
                    }
                }
            }
        }
    }
}

@Composable
private fun SummaryMiniBox(title: String, amount: Long, bgColor: Color, textColor: Color, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .background(bgColor, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Text(title, fontSize = 14.sp, color = TextDark, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(2.dp))
        Text(BanglaFormat.formatTaka(amount), fontSize = 20.sp, fontWeight = FontWeight.Bold, color = textColor)
    }
}

@Composable
private fun CustomerRowCard(customer: Customer, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = PureWhite),
        border = BorderStroke(1.dp, PrimaryGreen.copy(alpha = 0.25f))
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    customer.name,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = TextDark,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(4.dp))
                Text(BanglaFormat.toBanglaDigits(customer.phone), fontSize = 16.sp, color = TextMuted)
            }
            Spacer(Modifier.width(12.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(if (customer.totalDue > 0) "বাকি" else "হিসাব", fontSize = 13.sp, color = TextMuted)
                Text(
                    if (customer.totalDue == 0L) "পরিশোধিত" else BanglaFormat.formatTaka(customer.totalDue),
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (customer.totalDue > 0) DueRed else DeepGreen
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CustomerDetailScreen(
    customer: Customer,
    transactions: List<Transaction>,
    onBack: () -> Unit,
    onAddTransaction: (TransactionType, Long, Long, String) -> Unit,
    onDeleteTransaction: (Long) -> Unit,
    onDeleteCustomer: () -> Unit
) {
    val context = LocalContext.current
    var dialogType by remember { mutableStateOf<TransactionType?>(null) }
    var txToDelete by remember { mutableStateOf<Transaction?>(null) }
    var showDeleteCustomerConfirm by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = ScreenBg,
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "পিছনে যান", tint = PureWhite)
                    }
                },
                title = {
                    Column {
                        Text(customer.name, fontWeight = FontWeight.Bold, fontSize = 20.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(BanglaFormat.toBanglaDigits(customer.phone), fontSize = 14.sp, color = PureWhite.copy(alpha = 0.85f))
                    }
                },
                actions = {
                    IconButton(onClick = { BanglaFormat.dialPhone(context, customer.phone) }) {
                        Icon(Icons.Default.Phone, contentDescription = "কল করুন", tint = PureWhite)
                    }
                    IconButton(onClick = { showDeleteCustomerConfirm = true }) {
                        Icon(Icons.Default.Delete, contentDescription = "ক্রেতা মুছুন", tint = PureWhite)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = DeepGreen, titleContentColor = PureWhite)
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 14.dp)
        ) {
            Spacer(Modifier.height(12.dp))
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = PureWhite),
                border = BorderStroke(1.5.dp, PrimaryGreen.copy(alpha = 0.35f))
            ) {
                Column(modifier = Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("বর্তমান মোট বাকি", fontSize = 16.sp, color = TextMuted, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        BanglaFormat.formatTaka(customer.totalDue),
                        fontSize = 34.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (customer.totalDue > 0) DueRed else DeepGreen
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = { dialogType = TransactionType.CREDIT },
                    modifier = Modifier.weight(1f).height(62.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = DueRed)
                ) { Text("বাকি দিলাম", fontSize = 19.sp, fontWeight = FontWeight.Bold) }

                Button(
                    onClick = { dialogType = TransactionType.PAYMENT },
                    modifier = Modifier.weight(1f).height(62.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = DeepGreen)
                ) { Text("টাকা পেলাম", fontSize = 19.sp, fontWeight = FontWeight.Bold) }
            }

            Spacer(Modifier.height(10.dp))

            OutlinedButton(
                onClick = { BanglaFormat.openWhatsAppReminder(context, customer) },
                modifier = Modifier.fillMaxWidth().height(54.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.outlinedButtonColors(containerColor = SoftGreenBg, contentColor = DeepGreen),
                border = BorderStroke(1.5.dp, DeepGreen)
            ) {
                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Text("হোয়াটসঅ্যাপে মনে করিয়ে দিন", fontSize = 17.sp, fontWeight = FontWeight.Bold)
            }

            Spacer(Modifier.height(14.dp))
            Text("লেনদেনের ইতিহাস", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = TextDark)
            Spacer(Modifier.height(8.dp))

            if (transactions.isEmpty()) {
                Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    Text("এখনো কোনো লেনদেন হয়নি", fontSize = 17.sp, color = TextMuted)
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(bottom = 16.dp)
                ) {
                    items(transactions, key = { it.id }) { tx ->
                        TransactionRowCard(transaction = tx, onDeleteClick = { txToDelete = tx })
                    }
                }
            }
        }
    }

    if (dialogType != null) {
        AddTransactionDialog(
            type = dialogType!!,
            onDismiss = { dialogType = null },
            onSave = { amount, dateMillis, note ->
                onAddTransaction(dialogType!!, amount, dateMillis, note)
                dialogType = null
                Toast.makeText(context, "হিসাব সংরক্ষণ করা হয়েছে", Toast.LENGTH_SHORT).show()
            }
        )
    }

    if (txToDelete != null) {
        AlertDialog(
            onDismissRequest = { txToDelete = null },
            title = { Text("লেনদেন মুছবেন?", fontWeight = FontWeight.Bold) },
            text = { Text("${BanglaFormat.formatTaka(txToDelete!!.amount)} এর হিসাবটি মুছে ফেলতে চান?", fontSize = 16.sp) },
            confirmButton = {
                Button(
                    onClick = { onDeleteTransaction(txToDelete!!.id); txToDelete = null },
                    colors = ButtonDefaults.buttonColors(containerColor = DueRed)
                ) { Text("মুছে ফেলুন") }
            },
            dismissButton = { OutlinedButton(onClick = { txToDelete = null }) { Text("বাতিল") } }
        )
    }

    if (showDeleteCustomerConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteCustomerConfirm = false },
            title = { Text("ক্রেতা মুছে ফেলবেন?", fontWeight = FontWeight.Bold) },
            text = { Text("${customer.name}-এর সব হিসাব ও তথ্য চিরতরে মুছে যাবে।", fontSize = 16.sp) },
            confirmButton = {
                Button(
                    onClick = { showDeleteCustomerConfirm = false; onDeleteCustomer() },
                    colors = ButtonDefaults.buttonColors(containerColor = DueRed)
                ) { Text("হ্যাঁ, মুছুন") }
            },
            dismissButton = { OutlinedButton(onClick = { showDeleteCustomerConfirm = false }) { Text("বাতিল") } }
        )
    }
}

@Composable
private fun TransactionRowCard(transaction: Transaction, onDeleteClick: () -> Unit) {
    val isCredit = transaction.type == TransactionType.CREDIT
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = PureWhite),
        border = BorderStroke(1.dp, PrimaryGreen.copy(alpha = 0.2f))
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(color = if (isCredit) DueRedSoft else SoftGreenBg, shape = RoundedCornerShape(6.dp)) {
                        Text(
                            if (isCredit) "বাকি দিলাম" else "টাকা পেলাম",
                            color = if (isCredit) DueRed else DeepGreen,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    Text(BanglaFormat.formatDate(transaction.dateMillis), fontSize = 14.sp, color = TextMuted)
                }
                if (transaction.note.isNotBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(transaction.note, fontSize = 16.sp, color = TextDark)
                }
            }
            Spacer(Modifier.width(8.dp))
            Text(
                BanglaFormat.formatTaka(transaction.amount),
                fontSize = 19.sp,
                fontWeight = FontWeight.ExtraBold,
                color = if (isCredit) DueRed else DeepGreen
            )
            IconButton(onClick = onDeleteClick) {
                Icon(Icons.Default.Delete, contentDescription = "মুছুন", tint = TextMuted, modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun AddCustomerDialog(onDismiss: () -> Unit, onSave: (String, String) -> Unit) {
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PureWhite,
        title = { Text("নতুন ক্রেতা যোগ করুন", fontWeight = FontWeight.Bold, fontSize = 21.sp, color = DeepGreen) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it; errorMsg = null },
                    label = { Text("ক্রেতার নাম") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = phone,
                    onValueChange = { phone = it; errorMsg = null },
                    label = { Text("মোবাইল নম্বর") },
                    placeholder = { Text("017XXXXXXXX") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                if (errorMsg != null) Text(errorMsg!!, color = DueRed, fontSize = 14.sp)
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cleanName = name.trim()
                    val cleanPhone = BanglaFormat.toEnglishDigits(phone.trim()).filter { it.isDigit() }
                    when {
                        cleanName.isEmpty() -> errorMsg = "ক্রেতার নাম লিখুন"
                        cleanPhone.length < 11 -> errorMsg = "সঠিক ১১ সংখ্যার মোবাইল নম্বর দিন"
                        else -> onSave(cleanName, cleanPhone)
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = DeepGreen),
                modifier = Modifier.height(48.dp)
            ) { Text("সংরক্ষণ করুন", fontSize = 16.sp, fontWeight = FontWeight.Bold) }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss, modifier = Modifier.height(48.dp)) {
                Text("বাতিল", fontSize = 16.sp)
            }
        }
    )
}

@Composable
private fun AddTransactionDialog(type: TransactionType, onDismiss: () -> Unit, onSave: (Long, Long, String) -> Unit) {
    val context = LocalContext.current
    var amountText by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var dateMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    val isCredit = type == TransactionType.CREDIT

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PureWhite,
        title = {
            Text(
                if (isCredit) "বাকি দিলাম" else "টাকা পেলাম",
                fontWeight = FontWeight.Bold,
                fontSize = 22.sp,
                color = if (isCredit) DueRed else DeepGreen
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = amountText,
                    onValueChange = { amountText = it; errorMsg = null },
                    label = { Text("টাকার পরিমাণ (৳)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedButton(
                    onClick = {
                        val cal = Calendar.getInstance().apply { timeInMillis = dateMillis }
                        DatePickerDialog(
                            context,
                            { _, y, m, d ->
                                dateMillis = Calendar.getInstance().apply {
                                    set(y, m, d, 12, 0, 0); set(Calendar.MILLISECOND, 0)
                                }.timeInMillis
                            },
                            cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)
                        ).show()
                    },
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Default.DateRange, contentDescription = null, tint = DeepGreen)
                    Spacer(Modifier.width(8.dp))
                    Text("তারিখ: ${BanglaFormat.formatDate(dateMillis)}", fontSize = 16.sp, color = TextDark)
                }
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("নোট / বিবরণ (ঐচ্ছিক)") },
                    placeholder = { Text("যেমন: চাল, ডাল বা নগদ জমা") },
                    modifier = Modifier.fillMaxWidth()
                )
                if (errorMsg != null) Text(errorMsg!!, color = DueRed, fontSize = 14.sp)
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val engAmount = BanglaFormat.toEnglishDigits(amountText.trim()).filter { it.isDigit() }.toLongOrNull()
                    if (engAmount == null || engAmount <= 0L) errorMsg = "সঠিক টাকার পরিমাণ লিখুন"
                    else onSave(engAmount, dateMillis, note)
                },
                colors = ButtonDefaults.buttonColors(containerColor = if (isCredit) DueRed else DeepGreen),
                modifier = Modifier.height(48.dp)
            ) { Text("সংরক্ষণ করুন", fontSize = 16.sp, fontWeight = FontWeight.Bold) }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss, modifier = Modifier.height(48.dp)) {
                Text("বাতিল", fontSize = 16.sp)
            }
        }
    )
}

@Composable
private fun BackupRestoreDialog(onDismiss: () -> Unit, onBackup: () -> Unit, onRestore: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = PureWhite,
        title = { Text("ব্যাকআপ ও রিস্টোর", fontWeight = FontWeight.Bold, fontSize = 21.sp, color = DeepGreen) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("সব হিসাব আপনার ফোনের ফাইলে সুরক্ষিতভাবে সংরক্ষণ করুন অথবা পুরনো ফাইল থেকে ফিরে আনুন।", fontSize = 16.sp, color = TextDark)
                Button(
                    onClick = onBackup,
                    modifier = Modifier.fillMaxWidth().height(54.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = DeepGreen)
                ) { Text("ব্যাকআপ ফাইল সেভ করুন", fontSize = 17.sp, fontWeight = FontWeight.Bold) }
                OutlinedButton(
                    onClick = onRestore,
                    modifier = Modifier.fillMaxWidth().height(54.dp),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.5.dp, DeepGreen)
                ) { Text("ফাইল থেকে রিস্টোর করুন", fontSize = 17.sp, fontWeight = FontWeight.Bold, color = DeepGreen) }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("বন্ধ করুন", fontSize = 16.sp) } }
    )
}
