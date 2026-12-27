package by.kovalevskiy.driversalary.data.db;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.room.Database;
import androidx.room.Room;
import androidx.room.RoomDatabase;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

import by.kovalevskiy.driversalary.data.dao.AppDao;
import by.kovalevskiy.driversalary.data.entity.Receipt;
import by.kovalevskiy.driversalary.data.entity.Salary;
import by.kovalevskiy.driversalary.data.entity.Trip;

@Database(entities = {Trip.class, Receipt.class, Salary.class}, version = 9, exportSchema = false)
public abstract class AppDatabase extends RoomDatabase {

    private static volatile AppDatabase INSTANCE;

    public abstract AppDao appDao();

    public static final Migration MIGRATION_7_8 = new Migration(7, 8) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE trips ADD COLUMN countriesJson TEXT");
            database.execSQL("ALTER TABLE receipts ADD COLUMN currency TEXT DEFAULT 'BYN'");
            database.execSQL("ALTER TABLE salaries ADD COLUMN currency TEXT DEFAULT 'BYN'");
            database.execSQL("ALTER TABLE salaries ADD COLUMN detailsText TEXT");
            database.execSQL("ALTER TABLE salaries ADD COLUMN paymentsJson TEXT");
            database.execSQL("ALTER TABLE salaries ADD COLUMN isClosed INTEGER NOT NULL DEFAULT 0");
            database.execSQL("ALTER TABLE trips ADD COLUMN advanceAmount INTEGER NOT NULL DEFAULT 0");
            database.execSQL("ALTER TABLE trips ADD COLUMN advanceCurrency TEXT DEFAULT 'BYN'");
        }
    };

    public static final Migration MIGRATION_8_9 = new Migration(8, 9) {
        @Override
        public void migrate(@NonNull SupportSQLiteDatabase database) {
            database.execSQL("ALTER TABLE trips ADD COLUMN tripNumber TEXT");
        }
    };

    public static AppDatabase getInstance(Context context) {
        if (INSTANCE == null) {
            synchronized (AppDatabase.class) {
                if (INSTANCE == null) {
                    INSTANCE = Room.databaseBuilder(
                                    context.getApplicationContext(),
                                    AppDatabase.class,
                                    "driver_salary_db"
                            )
                            .addMigrations(MIGRATION_7_8, MIGRATION_8_9)
                            .allowMainThreadQueries()
                            .build();
                }
            }
        }
        return INSTANCE;
    }
}
