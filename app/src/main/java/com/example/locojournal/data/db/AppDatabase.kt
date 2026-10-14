package com.example.locojournal.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.locojournal.data.model.CalendarSettings
import com.example.locojournal.data.model.DayOverride
import com.example.locojournal.data.model.DayType
import com.example.locojournal.data.model.ParkingSession
import com.example.locojournal.data.model.Route
import com.example.locojournal.data.model.Shift
import com.example.locojournal.data.model.ShiftFieldRequirements
import com.example.locojournal.data.model.WorkEntry

@Database(
    entities = [WorkEntry::class, ParkingSession::class, DayType::class, CalendarSettings::class, DayOverride::class, Shift::class, Route::class, ShiftFieldRequirements::class],
    version = 14,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun workEntryDao(): WorkEntryDao
    abstract fun parkingSessionDao(): ParkingSessionDao
    abstract fun calendarDao(): CalendarDao
    abstract fun shiftDao(): ShiftDao
    abstract fun routeDao(): RouteDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        /** Новое поле forceInclude — сохраняем уже записанные смены, а не пересоздаём БД. */
        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE parking_sessions ADD COLUMN forceInclude INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** Новые таблицы для вкладки «Календарь» (цикл смен, справочник типов дня, переопределения). Данные сеются лениво — см. CalendarRepository.ensureSeeded. */
        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `day_types` (`letter` TEXT NOT NULL, `fullName` TEXT NOT NULL, `colorHex` TEXT NOT NULL, `isCycleType` INTEGER NOT NULL, PRIMARY KEY(`letter`))")
                db.execSQL("CREATE TABLE IF NOT EXISTS `calendar_settings` (`id` INTEGER NOT NULL, `anchorDate` TEXT NOT NULL, `cycleLetters` TEXT NOT NULL, PRIMARY KEY(`id`))")
                db.execSQL("CREATE TABLE IF NOT EXISTS `day_overrides` (`date` TEXT NOT NULL, `letter` TEXT NOT NULL, PRIMARY KEY(`date`))")
            }
        }

        /**
         * Смены (Shift) и маршруты (Route) для связи Календарь↔Маршрут — см. prompt.md, раздел 3.
         * isWorkDay в day_types — от него зависит поведение тапа по дню (создавать смену или нет);
         * UPDATE нужен, т.к. day_types уже мог быть засеян в 1.4 без этой колонки.
         */
        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE day_types ADD COLUMN isWorkDay INTEGER NOT NULL DEFAULT 0")
                db.execSQL("UPDATE day_types SET isWorkDay = 1 WHERE letter IN ('Д','Н','П','И')")
                db.execSQL("CREATE TABLE IF NOT EXISTS `shifts` (`date` TEXT NOT NULL, `composer` TEXT, `receptionEndTime` INTEGER, `handoverEndTime` INTEGER, PRIMARY KEY(`date`))")
                db.execSQL("CREATE TABLE IF NOT EXISTS `routes` (`id` INTEGER NOT NULL, `shiftDate` TEXT NOT NULL, `locomotive` TEXT, `fuelReceivedLiters` REAL, `fuelReceivedKg` REAL, `fuelHandedLiters` REAL, `fuelHandedKg` REAL, PRIMARY KEY(`id`))")
            }
        }

        /** Настраиваемые обязательные поля для статуса «полностью заполнено» (иконка на Маршруте). Значения по умолчанию сеются лениво — см. ShiftRepository.ensureRequirementsSeeded. */
        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `shift_field_requirements` (`id` INTEGER NOT NULL, `requireComposer` INTEGER NOT NULL, `requireReceptionTime` INTEGER NOT NULL, `requireHandoverTime` INTEGER NOT NULL, `requireFuelHandedLiters` INTEGER NOT NULL, PRIMARY KEY(`id`))")
            }
        }

        /** Поля КПД/МПМЭ у маршрута — привязаны к локомотиву, как и он сам. */
        private val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE routes ADD COLUMN kpd TEXT")
                db.execSQL("ALTER TABLE routes ADD COLUMN mpme TEXT")
            }
        }

        /**
         * Локомотив был одним общим текстовым полем — разделяем на Серия/Номер (SQLite на API 26
         * не гарантирует ALTER...DROP COLUMN, поэтому пересоздаём таблицу). Старое значение
         * переносим в Номер как есть — это тестовые данные с телефона, отдельно серию из них не вычленить.
         */
        private val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE `routes_new` (`id` INTEGER NOT NULL, `shiftDate` TEXT NOT NULL, `locomotiveSeries` TEXT, `locomotiveNumber` TEXT, `kpd` TEXT, `mpme` TEXT, `fuelReceivedLiters` REAL, `fuelReceivedKg` REAL, `fuelHandedLiters` REAL, `fuelHandedKg` REAL, PRIMARY KEY(`id`))")
                db.execSQL("INSERT INTO `routes_new` (`id`, `shiftDate`, `locomotiveSeries`, `locomotiveNumber`, `kpd`, `mpme`, `fuelReceivedLiters`, `fuelReceivedKg`, `fuelHandedLiters`, `fuelHandedKg`) " +
                        "SELECT `id`, `shiftDate`, NULL, `locomotive`, `kpd`, `mpme`, `fuelReceivedLiters`, `fuelReceivedKg`, `fuelHandedLiters`, `fuelHandedKg` FROM `routes`")
                db.execSQL("DROP TABLE `routes`")
                db.execSQL("ALTER TABLE `routes_new` RENAME TO `routes`")
            }
        }

        /** Экипировка (дозаправка в течение смены) — расход теперь принято + экипировано − сдано. */
        private val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE routes ADD COLUMN fuelServicedLiters REAL")
                db.execSQL("ALTER TABLE routes ADD COLUMN fuelServicedKg REAL")
            }
        }

        /**
         * БАГ-2: сдача ночной смены выбиралась TimePickerDialog-ом на ТУ ЖЕ календарную дату, что
         * и приёмка, поэтому «сдача 05:00» после «приёмка 18:18» оказывалась РАНЬШЕ приёмки —
         * длительность смены не считалась («Отработано: —»). Новый код (ShiftFragment) сам
         * сдвигает такие сдачи на +24 часа при выборе; здесь чиним уже сохранённые записи.
         */
        private val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "UPDATE shifts SET handoverEndTime = handoverEndTime + 86400000 " +
                    "WHERE receptionEndTime IS NOT NULL AND handoverEndTime IS NOT NULL " +
                    "AND handoverEndTime <= receptionEndTime"
                )
            }
        }

        /**
         * Данные, не схема: новая палитра типов дня (по Obsidian-календарю пользователя, 15.10.2026).
         * Цвет меняется ТОЛЬКО если он остался заводским — выбранный пользователем в Настройках не трогаем.
         * Пары «старый → новый» продублированы здесь, а не взяты из DefaultCalendarData: миграция должна
         * навсегда остаться такой, какой была на момент выпуска, даже если палитра потом снова поменяется.
         */
        private val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                listOf(
                    Triple("Д",  "#4FC3F7", "#FACC15"),
                    Triple("Н",  "#7986CB", "#8B5CF6"),
                    Triple("О",  "#4DB6AC", "#C4B5FD"),
                    Triple("В",  "#9E9E9E", "#E2E8F0"),
                    Triple("П",  "#FF9800", "#F97316"),
                    Triple("И",  "#FFCA28", "#B87333"),
                    Triple("ОТ", "#66BB6A", "#4ADE80"),
                    Triple("ОВ", "#4DD0E1", "#2DD4BF"),
                    Triple("Б",  "#EF5350", "#EF4444"),
                    Triple("БД", "#E57373", "#F9A8D4"),
                    Triple("К",  "#BA68C8", "#38BDF8"),
                    Triple("У",  "#FFEE58", "#E879F9")
                ).forEach { (letter, old, new) ->
                    db.execSQL(
                        "UPDATE day_types SET colorHex = ? WHERE letter = ? AND UPPER(colorHex) = ?",
                        arrayOf(new, letter, old)
                    )
                }
            }
        }

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "loco_journal.db"
                )
                .addMigrations(MIGRATION_5_6, MIGRATION_6_7, MIGRATION_7_8, MIGRATION_8_9, MIGRATION_9_10, MIGRATION_10_11, MIGRATION_11_12, MIGRATION_12_13, MIGRATION_13_14)
                // На случай более ранних версий БД без миграции — пересоздаём
                .fallbackToDestructiveMigration()
                .build().also { INSTANCE = it }
            }
        }
    }
}
