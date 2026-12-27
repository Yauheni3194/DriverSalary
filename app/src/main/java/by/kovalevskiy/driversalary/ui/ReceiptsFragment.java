package by.kovalevskiy.driversalary.ui;

import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.graphics.Color;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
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

import com.google.android.material.chip.ChipGroup;
import com.google.android.material.textfield.TextInputLayout;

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

import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;

public class ReceiptsFragment extends Fragment {

    private static final List<String> CURRENCIES = Arrays.asList("BYN", "EUR", "USD", "RUB");

    private static final int FILTER_ALL = 0;
    private static final int FILTER_MONTH = 1;
    private static final int FILTER_TRIP = 2;

    private FragmentReceiptsBinding binding;
    private AppDatabase db;
    private SettingsManager settings;
    private List<Receipt> currentReceipts = new ArrayList<Receipt>();
    private final Map<Long, Trip> tripsCache = new HashMap<Long, Trip>();

    private int filterMode = FILTER_ALL;
    private YearMonth selectedMonth = YearMonth.now();
    private long selectedTripId = 0L;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        binding = FragmentReceiptsBinding.inflate(inflater, container, false);
        db = AppDatabase.getInstance(requireContext());
        settings = new SettingsManager(requireContext());

        if (savedInstanceState != null) {
            filterMode = savedInstanceState.getInt("filter_mode", FILTER_ALL);
            String ym = savedInstanceState.getString("selected_month", "");
            if (!ym.isEmpty()) {
                try {
                    selectedMonth = YearMonth.parse(ym);
                } catch (Exception ignored) {
                }
            }
            selectedTripId = savedInstanceState.getLong("selected_trip_id", 0L);
        }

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
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt("filter_mode", filterMode);
        outState.putString("selected_month", selectedMonth.toString());
        outState.putLong("selected_trip_id", selectedTripId);
    }

    @Override
    public void onResume() {
        super.onResume();
        if (binding != null && db != null) {
            loadReceipts();
        }
    }
    private void showFilterModeDialog() {
        String[] options = {"Все записи", "По году и месяцу...", "По конкретному рейсу..."};
        new AlertDialog.Builder(requireContext())
                .setTitle("Фильтр чеков и операций")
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
        List<String> years = new ArrayList<String>();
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
            binding.btnFilterReceipts.setText("Все записи ▼");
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
            Receipt r = getItem(position);
            float density = getResources().getDisplayMetrics().density;
            int padH = (int) (14 * density);
            int padV = (int) (10 * density);
            int marginSide = (int) (2 * density);

            LinearLayout wrapper = new LinearLayout(requireContext());
            wrapper.setOrientation(LinearLayout.VERTICAL);
            wrapper.setPadding(marginSide, marginSide, marginSide, marginSide);

            LinearLayout card = new LinearLayout(requireContext());
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(padH, padV, padH, padV);

            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(12 * density);

            TextView t1 = new TextView(requireContext());
            t1.setTextSize(15.5f);
            t1.setTypeface(null, Typeface.BOLD);

            String cur = (r.currency == null || r.currency.isEmpty()) ? "BYN" : r.currency;
            if (r.entryType == Receipt.TYPE_DEDUCTION) {
                t1.setText(String.format(Locale.getDefault(), "− %s — −%.2f %s (Штраф/удержание)", r.itemName, r.amount / 100.0, cur));
                t1.setTextColor(Color.parseColor("#C62828"));
                bg.setColor(Color.parseColor("#FFEBEE"));
                bg.setStroke(Math.max(2, (int) (1.2f * density)), Color.parseColor("#EF9A9A"));
            } else if (r.entryType == Receipt.TYPE_BONUS) {
                t1.setText(String.format(Locale.getDefault(), "+ %s — +%.2f %s (Доплата)", r.itemName, r.amount / 100.0, cur));
                t1.setTextColor(Color.parseColor("#1B5E20"));
                bg.setColor(Color.parseColor("#E8F5E9"));
                bg.setStroke(Math.max(2, (int) (1.2f * density)), Color.parseColor("#A5D6A7"));
            } else {
                t1.setText(String.format(Locale.getDefault(), "%s — +%.2f %s", r.itemName, r.amount / 100.0, cur));
                t1.setTextColor(Color.parseColor("#212121"));
                bg.setColor(Color.parseColor("#F5F7FA"));
                bg.setStroke(Math.max(2, (int) (1.2f * density)), Color.parseColor("#DCE2E8"));
            }

            card.setBackground(bg);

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

            TextView t2 = new TextView(requireContext());
            t2.setText(String.format(Locale.getDefault(), "Дата: %s | %s", r.date, tripLabel));
            t2.setTextSize(13f);
            t2.setTextColor(Color.parseColor("#616161"));
            t2.setPadding(0, (int) (3 * density), 0, 0);

            card.addView(t1);
            card.addView(t2);
            wrapper.addView(card);
            return wrapper;
        }
    }

    private void showReceiptDialog(@Nullable Receipt existingReceipt) {
        View dialogView = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_add_receipt, null);
        ChipGroup chipGroupType = dialogView.findViewById(R.id.chip_group_entry_type);
        Spinner spinnerCategory = dialogView.findViewById(R.id.spinner_receipt_category);
        Button btnAddCategory = dialogView.findViewById(R.id.btn_add_receipt_category);
        Button btnRemoveCategory = dialogView.findViewById(R.id.btn_remove_receipt_category);
        EditText etComment = dialogView.findViewById(R.id.et_receipt_comment);
        TextInputLayout tilDate = dialogView.findViewById(R.id.til_receipt_date);
        TextInputLayout tilAmount = dialogView.findViewById(R.id.til_receipt_amount);
        EditText etDate = dialogView.findViewById(R.id.et_receipt_date);
        EditText etAmount = dialogView.findViewById(R.id.et_receipt_amount);
        Spinner spinnerCurrency = dialogView.findViewById(R.id.spinner_receipt_currency);
        TextView tvTripInfo = dialogView.findViewById(R.id.tv_receipt_trip_info);

        String parsedCategory = "";
        String parsedComment = "";
        if (existingReceipt != null && existingReceipt.itemName != null) {
            String rawName = existingReceipt.itemName.trim();
            int openIdx = rawName.indexOf(" (");
            if (openIdx > 0 && rawName.endsWith(")")) {
                parsedCategory = rawName.substring(0, openIdx).trim();
                parsedComment = rawName.substring(openIdx + 2, rawName.length() - 1).trim();
            } else {
                parsedCategory = rawName;
            }
        }
        etComment.setText(parsedComment);

        final String initialCategory = parsedCategory;
        final int[] selectedEntryType = {existingReceipt != null ? existingReceipt.entryType : Receipt.TYPE_RECEIPT};

        if (selectedEntryType[0] == Receipt.TYPE_BONUS) {
            chipGroupType.check(R.id.chip_type_bonus);
        } else if (selectedEntryType[0] == Receipt.TYPE_DEDUCTION) {
            chipGroupType.check(R.id.chip_type_deduction);
        } else {
            chipGroupType.check(R.id.chip_type_receipt);
        }

        Runnable applyTypeUi = () -> {
            boolean isOp = (selectedEntryType[0] == Receipt.TYPE_BONUS || selectedEntryType[0] == Receipt.TYPE_DEDUCTION);
            tilDate.setHint(isOp ? "Дата операции *" : "Дата чека *");
            tilAmount.setHint(isOp ? "Сумма *" : "Сумма по чеку *");
            setupEntryCategorySpinner(spinnerCategory, btnAddCategory, btnRemoveCategory, initialCategory, isOp);
        };

        applyTypeUi.run();

        chipGroupType.setOnCheckedStateChangeListener((group, checkedIds) -> {
            if (checkedIds.isEmpty()) return;
            int id = checkedIds.get(0);
            if (id == R.id.chip_type_bonus) selectedEntryType[0] = Receipt.TYPE_BONUS;
            else if (id == R.id.chip_type_deduction) selectedEntryType[0] = Receipt.TYPE_DEDUCTION;
            else selectedEntryType[0] = Receipt.TYPE_RECEIPT;
            applyTypeUi.run();
        });

        setupCurrencySpinner(spinnerCurrency, existingReceipt != null ? existingReceipt.currency : "BYN");

        etDate.setOnClickListener(v -> {
            etDate.setError(null);
            pickDate(etDate);
        });

        List<Trip> allTrips = db.appDao().getAllTrips();
        final long[] targetTripIdHolder = {0L};
        if (existingReceipt != null) {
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
                    .setTitle("Выберите рейс")
                    .setItems(items, (d, which) -> {
                        targetTripIdHolder[0] = (which == 0) ? 0L : allTrips.get(which - 1).id;
                        etDate.setError(null);
                        updateTripSelectorLabel(tvTripInfo, targetTripIdHolder[0], allTrips);
                    })
                    .show();
        });

        boolean isEdit = (existingReceipt != null);
        AlertDialog.Builder builder = new AlertDialog.Builder(requireContext())
                .setTitle(isEdit ? "Редактировать запись" : "Новая запись")
                .setView(dialogView)
                .setPositiveButton("Сохранить", null)
                .setNegativeButton("Отмена", null);
        if (isEdit) {
            builder.setNeutralButton("Удалить", (dialog, which) -> {
                db.appDao().deleteReceipt(existingReceipt);
                loadReceipts();
                Toast.makeText(requireContext(), "Запись удалена", Toast.LENGTH_SHORT).show();
            });
        }
        AlertDialog dialog = builder.create();
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            Object selCat = spinnerCategory.getSelectedItem();
            String categoryName = (selCat != null) ? selCat.toString().trim() : "";
            if (categoryName.isEmpty()) {
                Toast.makeText(requireContext(), "Выберите категорию", Toast.LENGTH_SHORT).show();
                return;
            }
            String comment = etComment.getText().toString().trim();
            String finalName = comment.isEmpty() ? categoryName : (categoryName + " (" + comment + ")");

            String dateStr = etDate.getText().toString().trim();
            if (dateStr.isEmpty()) {
                etDate.setError("Выберите дату");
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
                receipt.itemName = finalName;
                receipt.date = dateStr;
                receipt.amount = amountKopecks;
                receipt.currency = selectedCur;
                receipt.entryType = selectedEntryType[0];
                if (isEdit) {
                    db.appDao().updateReceipt(receipt);
                    Toast.makeText(requireContext(), "Запись обновлена!", Toast.LENGTH_SHORT).show();
                } else {
                    db.appDao().insertReceipt(receipt);
                    Toast.makeText(requireContext(), "Запись добавлена!", Toast.LENGTH_SHORT).show();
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
                                .setTitle("Дата вне дат рейса")
                                .setMessage("Указанная дата (" + dateStr + ") не входит в период рейса №" +
                                        targetTrip.getDisplayNumber() + " (" + rangeText + ").\n\nВсё равно сохранить?")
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

    private void setupEntryCategorySpinner(Spinner spinner, Button btnAdd, Button btnRemove, String initialCategory, boolean isOperation) {
        List<String> items = new ArrayList<String>(isOperation ? settings.getOperationCategories() : settings.getReceiptCategories());
        if (initialCategory != null && !initialCategory.isEmpty()) {
            boolean found = false;
            for (String s : items) {
                if (s.equalsIgnoreCase(initialCategory)) {
                    found = true;
                    break;
                }
            }
            if (!found) {
                items.add(0, initialCategory);
            }
        }
        if (items.isEmpty()) {
            items.add(isOperation ? "Разовая операция" : "Чек");
        }

        ArrayAdapter<String> adapter = new ArrayAdapter<String>(requireContext(),
                android.R.layout.simple_spinner_item, items);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);

        if (initialCategory != null && !initialCategory.isEmpty()) {
            for (int i = 0; i < items.size(); i++) {
                if (items.get(i).equalsIgnoreCase(initialCategory)) {
                    spinner.setSelection(i);
                    break;
                }
            }
        }

        btnAdd.setOnClickListener(v -> {
            EditText etNewCat = new EditText(requireContext());
            etNewCat.setHint(isOperation ? "Название операции (напр. Премия)" : "Название категории (напр. Страховка)");
            LinearLayout box = new LinearLayout(requireContext());
            box.setPadding(48, 24, 48, 8);
            box.addView(etNewCat, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            new AlertDialog.Builder(requireContext())
                    .setTitle(isOperation ? "Новая категория операции" : "Новая категория чека")
                    .setView(box)
                    .setPositiveButton("Добавить", (d, w) -> {
                        String cat = etNewCat.getText().toString().trim();
                        if (cat.isEmpty()) return;
                        if (isOperation) settings.addOperationCategory(cat);
                        else settings.addReceiptCategory(cat);
                        items.clear();
                        items.addAll(isOperation ? settings.getOperationCategories() : settings.getReceiptCategories());
                        adapter.notifyDataSetChanged();
                        int newIdx = items.indexOf(cat);
                        if (newIdx >= 0) spinner.setSelection(newIdx);
                    })
                    .setNegativeButton("Отмена", null)
                    .show();
        });

        btnRemove.setOnClickListener(v -> {
            List<String> currentCats = isOperation ? settings.getOperationCategories() : settings.getReceiptCategories();
            if (currentCats.isEmpty()) {
                Toast.makeText(requireContext(), "Список категорий пуст", Toast.LENGTH_SHORT).show();
                return;
            }
            String[] catArray = currentCats.toArray(new String[0]);
            new AlertDialog.Builder(requireContext())
                    .setTitle("Удалить категорию")
                    .setItems(catArray, (d, which) -> {
                        String toRemove = catArray[which];
                        if (isOperation) settings.removeOperationCategory(toRemove);
                        else settings.removeReceiptCategory(toRemove);
                        items.clear();
                        items.addAll(isOperation ? settings.getOperationCategories() : settings.getReceiptCategories());
                        if (items.isEmpty()) items.add(isOperation ? "Разовая операция" : "Чек");
                        adapter.notifyDataSetChanged();
                        spinner.setSelection(0);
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
        ArrayAdapter<String> adapter = new ArrayAdapter<String>(requireContext(), android.R.layout.simple_spinner_item, CURRENCIES);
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