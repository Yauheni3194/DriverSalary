package by.kovalevskiy.driversalary.data.dao;

import androidx.room.Dao;
import androidx.room.Delete;
import androidx.room.Insert;
import androidx.room.OnConflictStrategy;
import androidx.room.Query;
import androidx.room.Update;

import java.util.List;

import by.kovalevskiy.driversalary.data.entity.Receipt;
import by.kovalevskiy.driversalary.data.entity.Salary;
import by.kovalevskiy.driversalary.data.entity.Trip;

@Dao
public interface AppDao {
    // --- Рейсы ---
    @Insert
    void insertTrip(Trip trip);

    @Update
    void updateTrip(Trip trip);

    @Delete
    void deleteTrip(Trip trip);

    // Получить текущий активный рейс ("В пути"), если он есть
    @Query("SELECT * FROM trips WHERE isCompleted = 0 LIMIT 1")
    Trip getActiveTrip();

    // Завершённые рейсы за конкретный месяц (по дате окончания)
    @Query("SELECT * FROM trips WHERE isCompleted = 1 AND endDate LIKE :yearMonth || '%' ORDER BY endDate DESC, id DESC")
    List<Trip> getCompletedTripsByMonth(String yearMonth);

    // Все завершённые рейсы
    @Query("SELECT * FROM trips WHERE isCompleted = 1 ORDER BY endDate DESC, id DESC")
    List<Trip> getAllCompletedTrips();

    @Query("SELECT * FROM trips ORDER BY isCompleted ASC, endDate DESC, startDate DESC, id DESC")
    List<Trip> getAllTrips();

    @Query("SELECT * FROM trips WHERE id = :tripId LIMIT 1")
    Trip getTripById(long tripId);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insertTripWithId(Trip trip);

    @Query("DELETE FROM trips")
    void deleteAllTrips();


    // --- Чеки ---
    @Insert
    void insertReceipt(Receipt receipt);

    @Update
    void updateReceipt(Receipt receipt);

    @Delete
    void deleteReceipt(Receipt receipt);

    @Query("SELECT * FROM receipts WHERE tripId = :tripId ORDER BY date ASC, id ASC")
    List<Receipt> getReceiptsByTripId(long tripId);

    @Query("SELECT r.* FROM receipts r INNER JOIN trips t ON r.tripId = t.id WHERE t.isCompleted = 1 AND t.endDate LIKE :yearMonth || '%' ORDER BY r.date ASC, r.id ASC")
    List<Receipt> getReceiptsByTripMonth(String yearMonth);

    @Query("SELECT * FROM receipts ORDER BY date ASC, id ASC")
    List<Receipt> getAllReceipts();

    @Query("DELETE FROM receipts WHERE tripId = :tripId")
    void deleteReceiptsByTripId(long tripId);

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void insertReceiptWithId(Receipt receipt);

    @Query("DELETE FROM receipts")
    void deleteAllReceipts();



    // --- Зарплата ---
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    void saveSalary(Salary salary);

    @Delete
    void deleteSalary(Salary salary);

    @Query("SELECT * FROM salaries WHERE month = :yearMonth LIMIT 1")
    Salary getSalaryByMonth(String yearMonth);

    @Query("SELECT * FROM salaries ORDER BY month DESC")
    List<Salary> getAllSalaries();

    @Query("DELETE FROM salaries")
    void deleteAllSalaries();

}
