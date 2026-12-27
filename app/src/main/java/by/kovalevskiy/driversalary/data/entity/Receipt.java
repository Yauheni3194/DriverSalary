package by.kovalevskiy.driversalary.data.entity;

import androidx.room.Entity;
import androidx.room.ForeignKey;
import androidx.room.Index;
import androidx.room.PrimaryKey;

@Entity(
        tableName = "receipts",
        foreignKeys = @ForeignKey(
                entity = Trip.class,
                parentColumns = "id",
                childColumns = "tripId",
                onDelete = ForeignKey.CASCADE
        ),
        indices = {@Index("tripId")}
)
public class Receipt {
    @PrimaryKey(autoGenerate = true)
    public long id;

    public String itemName;       // Товар или услуга
    public String date;           // Дата чека ("2026-12-12")
    public long amount;           // Сумма по чеку (в копейках/центах)
    public long tripId;           // Обязательный ID рейса
    public String currency;       // Валюта чека ("BYN", "EUR", "USD", "RUB")
}
