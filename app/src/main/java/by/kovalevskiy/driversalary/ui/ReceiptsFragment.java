package by.kovalevskiy.driversalary.ui;

import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

import by.kovalevskiy.driversalary.R;
import by.kovalevskiy.driversalary.data.db.AppDatabase;
import by.kovalevskiy.driversalary.data.entity.Receipt;
import by.kovalevskiy.driversalary.data.entity.Trip;
import by.kovalevskiy.driversalary.databinding.FragmentReceiptsBinding;
import java.time.LocalDate;

public class ReceiptsFragment extends Fragment {

    private FragmentReceiptsBinding binding;
    private AppDatabase db;
    private List<Receipt> currentReceipts = new ArrayList<>();

    // Режимы фильтра: 0 = Все чеки, 1 = Все чеки за месяц, 2 = Конкретный рейс
    private int filterMode = 0;
    private String selectedMonthFilter = "";
    private String selectedMonthTitle = "";
    private long selectedTripFilterId = -1;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        binding = FragmentReceiptsBinding.inflate(inflater, container, false);
        db = AppDatabase.getInstance(requireContext());

        binding.btnFilterReceipts.setOnClickListener(v -> showTripFilterDialog());

        loadReceipts();

        binding.btnAddReceipt.setOnClickListener(v -> {
            List<Trip> trips = db.appDao().getAllTrips();
            if (trips.isEmpty()) {
                Toast.makeText(requireContext(), "Сначала создайте хотя бы один рейс!", Toast.LENGTH_LONG).show();
                return;
            }
            showReceiptDialog(null, trips);
        });

        binding.listReceipts.setOnItemClickListener((parent, view, position, id) -> {
            Receipt selected = currentReceipts.get(position);
            List<Trip> trips = db.appDao().getAllTrips();
            showReceiptDialog(selected, trips);
        });

        return binding.getRoot();
    }

    private void showTripFilterDialog() {
        int startYear = 2026;
        int endYear = Math.max(YearMonth.now().getYear(), startYear) + 1;

        List<String> yearOptions = new ArrayList<>();
        yearOptions.add("Все чеки (сбросить фильтр)");
        for (int year = startYear; year <= endYear; year++) {
            yearOptions.add(String.valueOf(year));
        }

        new AlertDialog.Builder(requireContext())
                .setTitle("Шаг 1: Выберите год")
                .setItems(yearOptions.toArray(new String[0]), (dialog, which) -> {
                    if (which == 0) {
                        filterMode = 0;
                        loadReceipts();
                    } else {
                        int pickedYear = Integer.parseInt(yearOptions.get(which));
                        showMonthForReceiptsDialog(pickedYear);
                    }
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    private void showMonthForReceiptsDialog(int pickedYear) {
        String[] monthNames = {
                "Январь", "Февраль", "Март", "Апрель", "Май", "Июнь",
                "Июль", "Август", "Сентябрь", "Октябрь", "Ноябрь", "Декабрь"
        };

        new AlertDialog.Builder(requireContext())
                .setTitle("Шаг 2: Месяц (" + pickedYear + ")")
                .setItems(monthNames, (dialog, monthIndex) -> {
                    String yearMonthStr = String.format(Locale.US, "%04d-%02d", pickedYear, monthIndex + 1);
                    String title = monthNames[monthIndex] + " " + pickedYear;
                    showTripsInMonthDialog(yearMonthStr, title);
                })
                .setNegativeButton("Назад", (d, w) -> showTripFilterDialog())
                .show();
    }

    private void showTripsInMonthDialog(String yearMonthStr, String periodTitle) {
        List<Trip> monthTrips = db.appDao().getCompletedTripsByMonth(yearMonthStr);

        List<String> options = new ArrayList<>();
        options.add("Все чеки за " + periodTitle);

        for (Trip t : monthTrips) {
            options.add(String.format(Locale.getDefault(),
                    "Рейс №%d (%s — %s)", t.id, t.startDate, t.endDate));
        }

        new AlertDialog.Builder(requireContext())
                .setTitle("Шаг 3: " + periodTitle)
                .setItems(options.toArray(new String[0]), (dialog, which) -> {
                    if (which == 0) {
                        filterMode = 1;
                        selectedMonthFilter = yearMonthStr;
                        selectedMonthTitle = periodTitle;
                    } else {
                        filterMode = 2;
                        selectedTripFilterId = monthTrips.get(which - 1).id;
                    }
                    loadReceipts();
                })
                .setNegativeButton("Назад", (d, w) -> {
                    int year = Integer.parseInt(yearMonthStr.substring(0, 4));
                    showMonthForReceiptsDialog(year);
                })
                .show();
    }

    private void loadReceipts() {
        if (filterMode == 0) {
            binding.btnFilterReceipts.setText("Фильтр: Все чеки ▼");
            currentReceipts = db.appDao().getAllReceipts();
        } else if (filterMode == 1) {
            binding.btnFilterReceipts.setText("Фильтр: " + selectedMonthTitle + " ▼");
            currentReceipts = db.appDao().getReceiptsByTripMonth(selectedMonthFilter);
        } else {
            binding.btnFilterReceipts.setText("Фильтр: Рейс №" + selectedTripFilterId + " ▼");
            currentReceipts = db.appDao().getReceiptsByTripId(selectedTripFilterId);
        }

        binding.listReceipts.setAdapter(new ReceiptsAdapter());
    }

    // Кастомный адаптер для красивого оформления карточек чеков
    private class ReceiptsAdapter extends BaseAdapter {
        @Override
        public int getCount() {
            return currentReceipts.size();
        }

        @Override
        public Receipt getItem(int position) {
            return currentReceipts.get(position);
        }

        @Override
        public long getItemId(int position) {
            return currentReceipts.get(position).id;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            if (convertView == null) {
                convertView = LayoutInflater.from(requireContext()).inflate(R.layout.item_receipt, parent, false);
            }

            Receipt r = getItem(position);
            Trip trip = db.appDao().getTripById(r.tripId);

            View root = convertView.findViewById(R.id.item_receipt_root);
            TextView tvTitle = convertView.findViewById(R.id.tv_receipt_title);
            TextView tvAmount = convertView.findViewById(R.id.tv_receipt_amount);
            TextView tvDate = convertView.findViewById(R.id.tv_receipt_date);
            TextView tvTripBadge = convertView.findViewById(R.id.tv_receipt_trip_badge);

            tvTitle.setText(String.format(Locale.getDefault(), "Чек №%d • %s", r.id, r.itemName));
            tvAmount.setText(String.format(Locale.getDefault(), "%.2f руб.", r.amount / 100.0));
            tvDate.setText("Дата: " + r.date);

            GradientDrawable cardBg = new GradientDrawable();
            cardBg.setCornerRadius(16f);

            GradientDrawable amountBg = new GradientDrawable();
            amountBg.setCornerRadius(10f);
            amountBg.setColor(Color.parseColor("#E3F2FD"));
            tvAmount.setBackground(amountBg);

            GradientDrawable badgeBg = new GradientDrawable();
            badgeBg.setCornerRadius(10f);

            if (trip != null && !trip.isCompleted) {
                // Чек относится к активному рейсу "В ПУТИ"
                cardBg.setColor(Color.parseColor("#FFFDF5"));
                cardBg.setStroke(2, Color.parseColor("#FFB300"));
                root.setBackground(cardBg);

                badgeBg.setColor(Color.parseColor("#FF8F00"));
                tvTripBadge.setBackground(badgeBg);
                tvTripBadge.setTextColor(Color.WHITE);
                tvTripBadge.setText(String.format(Locale.getDefault(), "Рейс №%d • В ПУТИ", trip.id));
            } else {
                // Обычная карточка чека завершённого рейса
                cardBg.setColor(Color.parseColor("#F5F5F5"));
                cardBg.setStroke(2, Color.parseColor("#E0E0E0"));
                root.setBackground(cardBg);

                badgeBg.setColor(Color.parseColor("#E8EAF6"));
                tvTripBadge.setBackground(badgeBg);
                tvTripBadge.setTextColor(Color.parseColor("#283593"));
                if (trip != null) {
                    tvTripBadge.setText(String.format(Locale.getDefault(), "Рейс №%d (%s)", trip.id, trip.endDate));
                } else {
                    tvTripBadge.setText("Рейс №" + r.tripId);
                }
            }

            return convertView;
        }
    }

    private String getTripShortInfo(long tripId) {
        Trip trip = db.appDao().getTripById(tripId);
        if (trip == null) {
            return "Рейс №" + tripId;
        }
        if (!trip.isCompleted) {
            return String.format(Locale.getDefault(), "Рейс №%d (с %s — В ПУТИ)", trip.id, trip.startDate);
        }
        return String.format(Locale.getDefault(), "Рейс №%d (%s — %s)", trip.id, trip.startDate, trip.endDate);
    }

    private void showReceiptDialog(@Nullable Receipt existingReceipt, List<Trip> allTrips) {
        View dialogView = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_add_receipt, null);
        EditText etItemName = dialogView.findViewById(R.id.et_item_name);
        EditText etDate = dialogView.findViewById(R.id.et_receipt_date);
        EditText etAmount = dialogView.findViewById(R.id.et_receipt_amount);
        TextView tvTripInfo = dialogView.findViewById(R.id.tv_receipt_trip_info);

        etDate.setOnClickListener(v -> {
            etDate.setError(null);
            Calendar c = Calendar.getInstance();
            new DatePickerDialog(requireContext(), (view, year, month, day) -> {
                etDate.setText(String.format(Locale.US, "%04d-%02d-%02d", year, month + 1, day));
            }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show();
        });

        boolean isEditMode = (existingReceipt != null);
        long initialTripId = isEditMode
                ? existingReceipt.tripId
                : (filterMode == 2 && selectedTripFilterId != -1 ? selectedTripFilterId : allTrips.get(0).id);

        final long[] chosenTripId = {initialTripId};

        if (isEditMode) {
            etItemName.setText(existingReceipt.itemName);
            etDate.setText(existingReceipt.date);
            etAmount.setText(String.format(Locale.US, "%.2f", existingReceipt.amount / 100.0));
        }
        tvTripInfo.setText("Привязка: " + getTripShortInfo(chosenTripId[0]) + " (нажмите чтобы сменить)");

        tvTripInfo.setOnClickListener(v -> {
            List<String> tripNames = new ArrayList<>();
            for (Trip t : allTrips) {
                tripNames.add(getTripShortInfo(t.id));
            }
            new AlertDialog.Builder(requireContext())
                    .setTitle("Выберите рейс для чека")
                    .setItems(tripNames.toArray(new String[0]), (d, which) -> {
                        chosenTripId[0] = allTrips.get(which).id;
                        etDate.setError(null);
                        tvTripInfo.setText("Привязка: " + getTripShortInfo(chosenTripId[0]) + " (нажмите чтобы сменить)");
                    })
                    .show();
        });

        AlertDialog.Builder builder = new AlertDialog.Builder(requireContext())
                .setTitle(isEditMode ? "Чек №" + existingReceipt.id : "Новый чек")
                .setView(dialogView)
                .setPositiveButton("Сохранить", null)
                .setNegativeButton("Отмена", null);

        if (isEditMode) {
            builder.setNeutralButton("Удалить", (dialog, which) -> {
                db.appDao().deleteReceipt(existingReceipt);
                loadReceipts();
                Toast.makeText(requireContext(), "Чек удален", Toast.LENGTH_SHORT).show();
            });
        }

        AlertDialog dialog = builder.create();
        dialog.show();

        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String name = etItemName.getText().toString().trim();
            String dateStr = etDate.getText().toString().trim();
            if (name.isEmpty()) {
                etItemName.setError("Введите название");
                return;
            }
            if (dateStr.isEmpty()) {
                etDate.setError("Выберите дату");
                return;
            }

            // Проверка: входит ли дата чека в промежуток выбранного рейса
            Trip targetTrip = db.appDao().getTripById(chosenTripId[0]);
            if (targetTrip != null) {
                LocalDate receiptDate = LocalDate.parse(dateStr);
                LocalDate tripStart = LocalDate.parse(targetTrip.startDate);

                if (receiptDate.isBefore(tripStart)) {
                    String msg = "Дата чека раньше старта рейса (" + targetTrip.startDate + ")";
                    etDate.setError(msg);
                    Toast.makeText(requireContext(), msg, Toast.LENGTH_LONG).show();
                    return;
                }
                if (targetTrip.isCompleted && targetTrip.endDate != null && !targetTrip.endDate.isEmpty()) {
                    LocalDate tripEnd = LocalDate.parse(targetTrip.endDate);
                    if (receiptDate.isAfter(tripEnd)) {
                        String msg = "Дата чека должна быть в рамках рейса (" + targetTrip.startDate + " — " + targetTrip.endDate + ")";
                        etDate.setError(msg);
                        Toast.makeText(requireContext(), msg, Toast.LENGTH_LONG).show();
                        return;
                    }
                }
            }

            long amountKopecks;
            try {
                double amountRub = Double.parseDouble(etAmount.getText().toString().trim().replace(",", "."));
                if (amountRub <= 0) {
                    etAmount.setError("Сумма должна быть больше 0");
                    return;
                }
                amountKopecks = Math.round(amountRub * 100);
            } catch (Exception e) {
                etAmount.setError("Введите корректную сумму");
                return;
            }

            Receipt receipt = isEditMode ? existingReceipt : new Receipt();
            receipt.tripId = chosenTripId[0];
            receipt.itemName = name;
            receipt.date = dateStr;
            receipt.amount = amountKopecks;

            if (isEditMode) {
                db.appDao().updateReceipt(receipt);
                Toast.makeText(requireContext(), "Чек обновлен!", Toast.LENGTH_SHORT).show();
            } else {
                db.appDao().insertReceipt(receipt);
                Toast.makeText(requireContext(), "Чек сохранен!", Toast.LENGTH_SHORT).show();
            }
            loadReceipts();
            dialog.dismiss();
        });
    }


}