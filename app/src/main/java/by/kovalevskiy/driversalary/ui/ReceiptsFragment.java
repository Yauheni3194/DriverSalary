package by.kovalevskiy.driversalary.ui;

import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import by.kovalevskiy.driversalary.R;
import by.kovalevskiy.driversalary.data.db.AppDatabase;
import by.kovalevskiy.driversalary.data.entity.Receipt;
import by.kovalevskiy.driversalary.data.entity.Trip;
import by.kovalevskiy.driversalary.databinding.FragmentReceiptsBinding;
import by.kovalevskiy.driversalary.service.SettingsManager;

public class ReceiptsFragment extends Fragment {

    private static final List<String> CURRENCIES = Arrays.asList("BYN", "EUR", "USD", "RUB");

    private static final int FILTER_ALL = 0;
    private static final int FILTER_MONTH = 1;
    private static final int FILTER_TRIP = 2;

    private FragmentReceiptsBinding binding;
    private AppDatabase db;
    private SettingsManager settings;
    private List<Receipt> currentReceipts = new ArrayList<>();
    private final Map<Long, Trip> tripsCache = new HashMap<>();

    private int filterMode = FILTER_ALL;
    private YearMonth selectedMonth = YearMonth.now();
    private long selectedTripId = 0L;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        binding = FragmentReceiptsBinding.inflate(inflater, container, false);
        db = AppDatabase.getInstance(requireContext());
        settings = new SettingsManager(requireContext());

        binding.btnFilterReceipts.setOnClickListener(v -> showFilterModeDialog());

        loadReceipts();

        binding.btnAddReceipt.setOnClickListener(v -> showReceiptDialog(null));

        binding.listReceipts.setOnItemClickListener((parent, view, position, id) -> {
            Receipt selectedReceipt = currentReceipts.get(position);
            showReceiptDialog(selectedReceipt);
        });

        return binding.getRoot();
    }

    @Override
    public void onResume() {
        super.onResume();
        if (binding != null && db != null) {
            loadReceipts();
        }
    }

    private void showFilterModeDialog() {
        String[] options = {
                "Все чеки",
                "По году и месяцу...",
                "По конкретному рейсу..."
        };

        new AlertDialog.Builder(requireContext())
                .setTitle("Фильтр чеков")
                .setItems(options, (dialog, which) -> {
                    if (which == 0) {
                        filterMode = FILTER_ALL;
                        loadReceipts();
                    } else if (which == 1) {
                        showYearPickerDialog();
                    } else if (which == 2) {
                        showTripFilterDialog();
                    }
                })
                .setNegativeButton("Отмена", null)
                .show();
    }

    private void showYearPickerDialog() {
        int startYear = 2026;
        int endYear = Math.max(YearMonth.now().getYear(), startYear) + 1;

        List<String> years = new ArrayList<>();
        for (int y = startYear; y <= endYear; y++) {
            years.add(String.valueOf(y));
        }
        String[] yearArray = years.toArray(new String[0]);

        new AlertDialog.Builder(requireContext())
                .setTitle("Выберите год")
                .setItems(yearArray, (dialog, which) -> {
                    int pickedYear = Integer.parseInt(yearArray[which]);
                    showMonthPickerDialog(pickedYear);
                })
                .setNegativeButton("Назад", (d, w) -> showFilterModeDialog())
                .show();
    }

    private void showMonthPickerDialog(int pickedYear) {
        String[] monthNames = {
                "Январь", "Февраль", "Март", "Апрель", "Май", "Июнь",
                "Июль", "Август", "Сентябрь", "Октябрь", "Ноябрь", "Декабрь"
        };

        new AlertDialog.Builder(requireContext())
                .setTitle("Выберите месяц (" + pickedYear + ")")
                .setItems(monthNames, (dialog, monthIndex) -> {
                    filterMode = FILTER_MONTH;
                    selectedMonth = YearMonth.of(pickedYear, monthIndex + 1);
                    loadReceipts();
                })
                .setNegativeButton("Назад", (d, w) -> showYearPickerDialog())
                .show();
    }

    private void showTripFilterDialog() {
        List<Trip> allTrips = db.appDao().getAllTrips();
        if (allTrips.isEmpty()) {
            Toast.makeText(requireContext(), "У вас пока нет сохранённых рейсов", Toast.LENGTH_SHORT).show();
            return;
        }

        String[] tripLabels = new String[allTrips.size()];
        for (int i = 0; i < allTrips.size(); i++) {
            Trip t = allTrips.get(i);
            String status = t.isCompleted ? (t.startDate + " — " + t.endDate) : ("с " + t.startDate + " (В пути)");
            tripLabels[i] = "Рейс №" + t.getDisplayNumber() + " (" + status + ")";
        }

        new AlertDialog.Builder(requireContext())
                .setTitle("Выберите рейс")
                .setItems(tripLabels, (dialog, which) -> {
                    filterMode = FILTER_TRIP;
                    selectedTripId = allTrips.get(which).id;
                    loadReceipts();
                })
                .setNegativeButton("Назад", (d, w) -> showFilterModeDialog())
                .show();
    }

    private void loadReceipts() {
        tripsCache.clear();
        for (Trip t : db.appDao().getAllTrips()) {
            tripsCache.put(t.id, t);
        }

        if (filterMode == FILTER_ALL) {
            binding.btnFilterReceipts.setText("Все чеки ▼");
            currentReceipts = db.appDao().getAllReceipts();
        } else if (filterMode == FILTER_MONTH) {
            DateTimeFormatter fmt = DateTimeFormatter.ofPattern("LLLL yyyy", new Locale("ru"));
            String title = selectedMonth.format(fmt);
            title = title.substring(0, 1).toUpperCase() + title.substring(1);
            binding.btnFilterReceipts.setText(title + " ▼");
            currentReceipts = db.appDao().getReceiptsByTripMonth(selectedMonth.toString());
        } else {
            Trip trip = tripsCache.get(selectedTripId);
            String label = (trip != null) ? ("Рейс №" + trip.getDisplayNumber() + " ▼") : "Выбранный рейс ▼";
            binding.btnFilterReceipts.setText(label);
            currentReceipts = db.appDao().getReceiptsByTripId(selectedTripId);
        }

        binding.listReceipts.setAdapter(new ReceiptsAdapter());
    }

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
                convertView = LayoutInflater.from(requireContext()).inflate(android.R.layout.simple_list_item_2, parent, false);
            }
            Receipt r = getItem(position);
            TextView t1 = convertView.findViewById(android.R.id.text1);
            TextView t2 = convertView.findViewById(android.R.id.text2);

            String cur = (r.currency == null || r.currency.isEmpty()) ? "BYN" : r.currency;
            t1.setText(String.format(Locale.getDefault(), "%s — %.2f %s", r.itemName, r.amount / 100.0, cur));

            String tripLabel;
            if (r.tripId > 0) {
                Trip linkedTrip = tripsCache.get(r.tripId);
                if (linkedTrip != null) {
                    String tripRange = linkedTrip.isCompleted
                            ? (linkedTrip.startDate + " — " + linkedTrip.endDate)
                            : ("старт " + linkedTrip.startDate + ", в пути");
                    tripLabel = "Рейс №" + linkedTrip.getDisplayNumber() + " (" + tripRange + ")";
                } else {
                    tripLabel = "Рейс №" + r.tripId;
                }
            } else {
                tripLabel = "Без привязки к рейсу";
            }

            t2.setText(String.format(Locale.getDefault(), "Дата чека: %s | %s", r.date, tripLabel));
            return convertView;
        }
    }
    private void showReceiptDialog(@Nullable Receipt existingReceipt) {
        View dialogView = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_add_receipt, null);
        Spinner spinnerCategory = dialogView.findViewById(R.id.spinner_receipt_category);
        Button btnAddCategory = dialogView.findViewById(R.id.btn_add_receipt_category);
        Button btnRemoveCategory = dialogView.findViewById(R.id.btn_remove_receipt_category);
        EditText etItemName = dialogView.findViewById(R.id.et_item_name);
        EditText etDate = dialogView.findViewById(R.id.et_receipt_date);
        EditText etAmount = dialogView.findViewById(R.id.et_receipt_amount);
        Spinner spinnerCurrency = dialogView.findViewById(R.id.spinner_receipt_currency);
        TextView tvTripInfo = dialogView.findViewById(R.id.tv_receipt_trip_info);
        setupCurrencySpinner(spinnerCurrency, existingReceipt != null ? existingReceipt.currency : "BYN");
        setupReceiptCategorySpinner(spinnerCategory, btnAddCategory, btnRemoveCategory, etItemName,
                existingReceipt != null ? existingReceipt.itemName : "");
        etDate.setOnClickListener(v -> {
            etDate.setError(null);
            pickDate(etDate);
        });
        List<Trip> allTrips = db.appDao().getAllTrips();
        final long[] targetTripIdHolder = {0L};
        if (existingReceipt != null) {
            etItemName.setText(existingReceipt.itemName);
            etDate.setText(existingReceipt.date);
            etAmount.setText(String.format(Locale.US, "%.2f", existingReceipt.amount / 100.0));
            targetTripIdHolder[0] = existingReceipt.tripId;
        } else {
            Trip activeTrip = db.appDao().getActiveTrip();
            if (activeTrip != null) {
                targetTripIdHolder[0] = activeTrip.id;
            }
        }
        updateTripSelectorLabel(tvTripInfo, targetTripIdHolder[0], allTrips);
        tvTripInfo.setOnClickListener(v -> {
            if (allTrips.isEmpty()) {
                Toast.makeText(requireContext(), "Нет доступных рейсов для привязки", Toast.LENGTH_SHORT).show();
                return;
            }
            String[] items = new String[allTrips.size() + 1];
            items[0] = "Без привязки к рейсу";
            for (int i = 0; i < allTrips.size(); i++) {
                Trip t = allTrips.get(i);
                items[i + 1] = "Рейс №" + t.getDisplayNumber() + " (" + t.startDate + (t.isCompleted ? " — " + t.endDate : ", В пути") + ")";
            }
            new AlertDialog.Builder(requireContext())
                    .setTitle("Выберите рейс для чека")
                    .setItems(items, (d, which) -> {
                        targetTripIdHolder[0] = (which == 0) ? 0L : allTrips.get(which - 1).id;
                        etDate.setError(null);
                        updateTripSelectorLabel(tvTripInfo, targetTripIdHolder[0], allTrips);
                    })
                    .show();
        });
        boolean isEdit = (existingReceipt != null);
        AlertDialog.Builder builder = new AlertDialog.Builder(requireContext())
                .setTitle(isEdit ? "Редактировать чек" : "Новый чек")
                .setView(dialogView)
                .setPositiveButton("Сохранить", null)
                .setNegativeButton("Отмена", null);
        if (isEdit) {
            builder.setNeutralButton("Удалить", (dialog, which) -> {
                db.appDao().deleteReceipt(existingReceipt);
                loadReceipts();
                Toast.makeText(requireContext(), "Чек удалён", Toast.LENGTH_SHORT).show();
            });
        }
        AlertDialog dialog = builder.create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String name = etItemName.getText().toString().trim();
            String dateStr = etDate.getText().toString().trim();
            if (name.isEmpty()) {
                etItemName.setError("Введите наименование");
                return;
            }
            if (dateStr.isEmpty()) {
                etDate.setError("Выберите дату чека");
                return;
            }
            long amountKopecks;
            try {
                double amountVal = Double.parseDouble(etAmount.getText().toString().trim().replace(",", "."));
                if (amountVal <= 0) {
                    etAmount.setError("Сумма должна быть больше 0");
                    return;
                }
                amountKopecks = Math.round(amountVal * 100);
            } catch (Exception e) {
                etAmount.setError("Введите корректную сумму");
                return;
            }

            long linkedTripId = targetTripIdHolder[0];
            String selectedCur = CURRENCIES.get(spinnerCurrency.getSelectedItemPosition());

            Runnable performSave = () -> {
                Receipt receipt = isEdit ? existingReceipt : new Receipt();
                receipt.tripId = linkedTripId;
                receipt.itemName = name;
                receipt.date = dateStr;
                receipt.amount = amountKopecks;
                receipt.currency = selectedCur;
                if (isEdit) {
                    db.appDao().updateReceipt(receipt);
                    Toast.makeText(requireContext(), "Чек обновлён!", Toast.LENGTH_SHORT).show();
                } else {
                    db.appDao().insertReceipt(receipt);
                    Toast.makeText(requireContext(), "Чек добавлен!", Toast.LENGTH_SHORT).show();
                }
                loadReceipts();
                dialog.dismiss();
            };

            if (linkedTripId > 0) {
                Trip targetTrip = db.appDao().getTripById(linkedTripId);
                if (targetTrip != null && targetTrip.startDate != null && !targetTrip.startDate.isEmpty()) {
                    LocalDate receiptDate = LocalDate.parse(dateStr);
                    LocalDate tripStart = LocalDate.parse(targetTrip.startDate);
                    boolean outOfRange = receiptDate.isBefore(tripStart);
                    if (!outOfRange && targetTrip.isCompleted && targetTrip.endDate != null && !targetTrip.endDate.isEmpty()) {
                        LocalDate tripEnd = LocalDate.parse(targetTrip.endDate);
                        outOfRange = receiptDate.isAfter(tripEnd);
                    }

                    if (outOfRange) {
                        String rangeText = targetTrip.isCompleted
                                ? (targetTrip.startDate + " — " + targetTrip.endDate)
                                : ("с " + targetTrip.startDate);
                        new AlertDialog.Builder(requireContext())
                                .setTitle("Дата чека вне дат рейса")
                                .setMessage("Дата чека (" + dateStr + ") не входит в период рейса №" +
                                        targetTrip.getDisplayNumber() + " (" + rangeText + ").\n\nВсё равно сохранить чек?")
                                .setPositiveButton("Сохранить всё равно", (d, w) -> performSave.run())
                                .setNegativeButton("Исправить дату", null)
                                .show();
                        return;
                    }
                }
            }

            performSave.run();
        });
    }

    private void setupReceiptCategorySpinner(Spinner spinner, Button btnAdd, Button btnRemove, EditText etTarget, String initialName) {
        List<String> items = new ArrayList<>();
        items.add("Выберите категорию из списка...");
        items.addAll(settings.getReceiptCategories());
        ArrayAdapter<String> adapter = new ArrayAdapter<>(requireContext(),
                android.R.layout.simple_spinner_item, items);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
        if (initialName != null && !initialName.isEmpty()) {
            for (int i = 1; i < items.size(); i++) {
                if (items.get(i).equalsIgnoreCase(initialName)) {
                    spinner.setSelection(i);
                    break;
                }
            }
        }
        final boolean[] skipFirst = {true};
        spinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int pos, long id) {
                if (skipFirst[0]) {
                    skipFirst[0] = false;
                    return;
                }
                if (pos > 0) {
                    etTarget.setText(items.get(pos));
                    etTarget.setError(null);
                }
            }
            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
        btnAdd.setOnClickListener(v -> {
            EditText etNewCat = new EditText(requireContext());
            etNewCat.setHint("Название категории (напр. Страховка)");
            LinearLayout box = new LinearLayout(requireContext());
            box.setPadding(48, 24, 48, 8);
            box.addView(etNewCat, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            new AlertDialog.Builder(requireContext())
                    .setTitle("Новая категория чека")
                    .setView(box)
                    .setPositiveButton("Добавить", (d, w) -> {
                        String cat = etNewCat.getText().toString().trim();
                        if (cat.isEmpty()) return;
                        settings.addReceiptCategory(cat);
                        items.clear();
                        items.add("Выберите категорию из списка...");
                        items.addAll(settings.getReceiptCategories());
                        adapter.notifyDataSetChanged();
                        int newIdx = items.indexOf(cat);
                        if (newIdx > 0) spinner.setSelection(newIdx);
                        etTarget.setText(cat);
                        etTarget.setError(null);
                    })
                    .setNegativeButton("Отмена", null)
                    .show();
        });
        btnRemove.setOnClickListener(v -> {
            List<String> currentCats = settings.getReceiptCategories();
            if (currentCats.isEmpty()) {
                Toast.makeText(requireContext(), "Список категорий пуст", Toast.LENGTH_SHORT).show();
                return;
            }
            String[] catArray = currentCats.toArray(new String[0]);
            new AlertDialog.Builder(requireContext())
                    .setTitle("Удалить категорию")
                    .setItems(catArray, (d, which) -> {
                        String toRemove = catArray[which];
                        settings.removeReceiptCategory(toRemove);
                        items.clear();
                        items.add("Выберите категорию из списка...");
                        items.addAll(settings.getReceiptCategories());
                        adapter.notifyDataSetChanged();
                        spinner.setSelection(0);
                        if (etTarget.getText().toString().trim().equalsIgnoreCase(toRemove)) {
                            etTarget.setText("");
                        }
                        Toast.makeText(requireContext(), "Удалено: " + toRemove, Toast.LENGTH_SHORT).show();
                    })
                    .setNegativeButton("Отмена", null)
                    .show();
        });
    }
    private void updateTripSelectorLabel(TextView tv, long tripId, List<Trip> allTrips) {
        if (tripId <= 0) {
            tv.setText("Привязка: без привязки к рейсу (нажмите, чтобы выбрать)");
            return;
        }
        for (Trip t : allTrips) {
            if (t.id == tripId) {
                tv.setText("Привязка: Рейс №" + t.getDisplayNumber() + " (" + t.startDate + ") [изменить]");
                return;
            }
        }
        tv.setText("Привязка: Рейс №" + tripId + " [изменить]");
    }
    private void setupCurrencySpinner(Spinner spinner, String selectedCurrency) {
        ArrayAdapter adapter = new ArrayAdapter<>(requireContext(), android.R.layout.simple_spinner_item, CURRENCIES);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
        if (selectedCurrency != null) {
            int idx = CURRENCIES.indexOf(selectedCurrency.toUpperCase(Locale.US));
            if (idx >= 0) spinner.setSelection(idx);
        }
    }
    private void pickDate(EditText target) {
        Calendar c = Calendar.getInstance();
        new DatePickerDialog(requireContext(), (view, year, month, day) -> {
            target.setText(String.format(Locale.US, "%04d-%02d-%02d", year, month + 1, day));
        }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show();
    }
    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}