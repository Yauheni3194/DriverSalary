package by.kovalevskiy.driversalary.ui;

import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.InputType;
import android.view.Gravity;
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

import com.google.android.material.textfield.TextInputLayout;

import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

import by.kovalevskiy.driversalary.R;
import by.kovalevskiy.driversalary.data.db.AppDatabase;
import by.kovalevskiy.driversalary.data.entity.Receipt;
import by.kovalevskiy.driversalary.data.entity.Trip;
import by.kovalevskiy.driversalary.databinding.FragmentTripsBinding;
import by.kovalevskiy.driversalary.service.SalaryService;
import by.kovalevskiy.driversalary.service.SettingsManager;

public class TripsFragment extends Fragment {

    private static final List<String> CURRENCIES = Arrays.asList("BYN", "EUR", "USD", "RUB");
    private static final String ADD_NEW_COUNTRY_OPTION = "+ Добавить новую страну...";

    private FragmentTripsBinding binding;
    private AppDatabase db;
    private SettingsManager settings;
    private SalaryService salaryService;
    private List<Trip> currentTrips = new ArrayList<>();

    private YearMonth selectedMonth = YearMonth.now();
    private boolean showAllMode = false;

    private static class RouteCountryRow {
        View rootView;
        Spinner spinnerCountry;
        EditText etDays;
        Spinner spinnerCur;
        List<String> itemsList;
        String lastValidCountry = "";
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        binding = FragmentTripsBinding.inflate(inflater, container, false);
        db = AppDatabase.getInstance(requireContext());
        settings = new SettingsManager(requireContext());
        salaryService = new SalaryService(db.appDao(), settings);

        binding.btnPrevMonth.setOnClickListener(v -> {
            showAllMode = false;
            selectedMonth = selectedMonth.minusMonths(1);
            loadTrips();
        });

        binding.btnNextMonth.setOnClickListener(v -> {
            showAllMode = false;
            selectedMonth = selectedMonth.plusMonths(1);
            loadTrips();
        });

        binding.btnFilterMonth.setOnClickListener(v -> showMonthYearPickerDialog());

        loadTrips();

        binding.btnAddTrip.setOnClickListener(v -> {
            Trip activeTrip = db.appDao().getActiveTrip();
            if (activeTrip != null) {
                new AlertDialog.Builder(requireContext())
                        .setTitle("Есть активный рейс")
                        .setMessage("Рейс №" + activeTrip.id + " (от " + activeTrip.startDate + ") сейчас находится в статусе «В пути».\n\nСначала завершите его, прежде чем открывать новый рейс.")
                        .setPositiveButton("Открыть рейс №" + activeTrip.id, (d, w) -> showTripDialog(activeTrip))
                        .setNegativeButton("Закрыть", null)
                        .show();
                return;
            }
            showTripDialog(null);
        });

        binding.listTrips.setOnItemClickListener((parent, view, position, id) -> {
            Trip selectedTrip = currentTrips.get(position);
            showTripDialog(selectedTrip);
        });

        return binding.getRoot();
    }

    @Override
    public void onResume() {
        super.onResume();
        if (binding != null && db != null) {
            loadTrips();
        }
    }

    private void showMonthYearPickerDialog() {
        int startYear = 2026;
        int endYear = Math.max(YearMonth.now().getYear(), startYear) + 1;

        List<String> options = new ArrayList<>();
        options.add("Показать все рейсы");

        for (int year = startYear; year <= endYear; year++) {
            options.add(String.valueOf(year));
        }

        String[] yearOptions = options.toArray(new String[0]);

        new AlertDialog.Builder(requireContext())
                .setTitle("Выберите год")
                .setItems(yearOptions, (dialog, which) -> {
                    if (which == 0) {
                        showAllMode = true;
                        loadTrips();
                    } else {
                        int pickedYear = Integer.parseInt(yearOptions[which]);
                        showMonthPickerDialog(pickedYear);
                    }
                })
                .setNegativeButton("Отмена", null)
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
                    showAllMode = false;
                    selectedMonth = YearMonth.of(pickedYear, monthIndex + 1);
                    loadTrips();
                })
                .setNegativeButton("Назад", (dialog, which) -> showMonthYearPickerDialog())
                .show();
    }

    private void loadTrips() {
        List<Trip> resultList = new ArrayList<>();

        Trip activeTrip = db.appDao().getActiveTrip();
        if (activeTrip != null) {
            resultList.add(activeTrip);
        }

        if (showAllMode) {
            binding.btnFilterMonth.setText("Все рейсы ▼");
            resultList.addAll(db.appDao().getAllCompletedTrips());
        } else {
            DateTimeFormatter fmt = DateTimeFormatter.ofPattern("LLLL yyyy", new Locale("ru"));
            String monthTitle = selectedMonth.format(fmt);
            monthTitle = monthTitle.substring(0, 1).toUpperCase() + monthTitle.substring(1);
            binding.btnFilterMonth.setText(monthTitle + " ▼");

            resultList.addAll(db.appDao().getCompletedTripsByMonth(selectedMonth.toString()));
        }

        currentTrips = resultList;
        binding.listTrips.setAdapter(new TripsAdapter());
    }

    private class TripsAdapter extends BaseAdapter {
        @Override
        public int getCount() {
            return currentTrips.size();
        }

        @Override
        public Trip getItem(int position) {
            return currentTrips.get(position);
        }

        @Override
        public long getItemId(int position) {
            return currentTrips.get(position).id;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            if (convertView == null) {
                convertView = LayoutInflater.from(requireContext()).inflate(R.layout.item_trip, parent, false);
            }

            Trip t = getItem(position);
            View root = convertView.findViewById(R.id.item_trip_root);
            TextView tvTitle = convertView.findViewById(R.id.tv_trip_title);
            TextView tvStatus = convertView.findViewById(R.id.tv_trip_status);
            TextView tvDetails = convertView.findViewById(R.id.tv_trip_details);

            int receiptsCount = db.appDao().getReceiptsByTripId(t.id).size();

            GradientDrawable cardBg = new GradientDrawable();
            cardBg.setCornerRadius(16f);

            GradientDrawable badgeBg = new GradientDrawable();
            badgeBg.setCornerRadius(10f);

            String routeSummary = buildRouteSummary(t);

            if (!t.isCompleted) {
                cardBg.setColor(Color.parseColor("#FFF8E1"));
                cardBg.setStroke(3, Color.parseColor("#FFA000"));
                root.setBackground(cardBg);

                badgeBg.setColor(Color.parseColor("#FF8F00"));
                tvStatus.setBackground(badgeBg);
                tvStatus.setText("В ПУТИ");
                tvStatus.setTextColor(Color.WHITE);

                tvTitle.setText(String.format(Locale.getDefault(), "Рейс №%d (старт %s)", t.id, t.startDate));
                StringBuilder sb = new StringBuilder();
                sb.append(String.format(Locale.getDefault(), "Одометр: %d км | Чеков: %d", t.startOdometer, receiptsCount));
                if (!routeSummary.isEmpty()) {
                    sb.append("\nМаршрут: ").append(routeSummary);
                }
                sb.append("\nНажмите, чтобы добавить чек или завершить рейс");
                tvDetails.setText(sb.toString());
            } else {
                cardBg.setColor(Color.parseColor("#F5F5F5"));
                cardBg.setStroke(2, Color.parseColor("#E0E0E0"));
                root.setBackground(cardBg);

                badgeBg.setColor(Color.parseColor("#2E7D32"));
                tvStatus.setBackground(badgeBg);
                tvStatus.setText("ЗАВЕРШЁН");
                tvStatus.setTextColor(Color.WHITE);

                long totalDays = SalaryService.calculateTotalDays(t.startDate, t.endDate);
                tvTitle.setText(String.format(Locale.getDefault(), "Рейс №%d (%s — %s)", t.id, t.startDate, t.endDate));

                StringBuilder sb = new StringBuilder();
                sb.append(String.format(Locale.getDefault(), "Пробег: %d км | Всего: %d дн. | Простой: %d дн. | Чеков: %d",
                        t.distance, totalDays, t.idleDays, receiptsCount));
                if (!routeSummary.isEmpty()) {
                    sb.append("\n").append(routeSummary);
                }
                tvDetails.setText(sb.toString());
            }
            return convertView;
        }
    }
    private String buildRouteSummary(Trip t) {
        List<SalaryService.TripLeg> legs = SalaryService.parseTripLegs(t);
        if (legs.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < legs.size(); i++) {
            SalaryService.TripLeg leg = legs.get(i);
            if (i > 0) sb.append(" → ");
            sb.append(leg.country).append(" (").append(leg.days).append(" дн., ").append(leg.currency).append(")");
        }
        return sb.toString();
    }
    private void showTripDialog(@Nullable Trip existingTrip) {
        View dialogView = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_add_trip, null);
        TextView tvDialogHint = dialogView.findViewById(R.id.tv_dialog_hint);
        EditText etStartDate = dialogView.findViewById(R.id.et_start_date);
        EditText etStartOdo = dialogView.findViewById(R.id.et_start_odo);
        EditText etEndDate = dialogView.findViewById(R.id.et_end_date);
        EditText etEndOdo = dialogView.findViewById(R.id.et_end_odo);
        LinearLayout containerRouteCountries = dialogView.findViewById(R.id.container_route_countries);
        Button btnAddRouteCountry = dialogView.findViewById(R.id.btn_add_route_country);
        TextInputLayout tilIdleDays = dialogView.findViewById(R.id.til_idle_days);
        EditText etIdleDays = dialogView.findViewById(R.id.et_idle_days);
        Button btnCalcSingleTrip = dialogView.findViewById(R.id.btn_calc_single_trip);
        Button btnAddReceiptInTrip = dialogView.findViewById(R.id.btn_add_receipt_in_trip);
        TextView tvTripReceipts = dialogView.findViewById(R.id.tv_trip_receipts);

        List<RouteCountryRow> routeRows = new ArrayList<>();
        btnAddRouteCountry.setOnClickListener(v ->
                addRouteCountryRow(containerRouteCountries, routeRows, "", 0, "")
        );

        etStartDate.setOnClickListener(v -> {
            etStartDate.setError(null);
            pickDate(etStartDate);
        });
        etEndDate.setOnClickListener(v -> {
            etEndDate.setError(null);
            pickDate(etEndDate);
        });

        boolean isEditMode = (existingTrip != null);
        if (!isEditMode) {
            List<Trip> completed = db.appDao().getAllCompletedTrips();
            if (!completed.isEmpty() && completed.get(0).endOdometer > 0) {
                etStartOdo.setText(String.valueOf(completed.get(0).endOdometer));
            }
            addRouteCountryRow(containerRouteCountries, routeRows, "", 0, "");
        } else {
            etStartDate.setText(existingTrip.startDate);
            etStartOdo.setText(String.valueOf(existingTrip.startOdometer));
            if (existingTrip.endDate != null && !existingTrip.endDate.isEmpty()) {
                etEndDate.setText(existingTrip.endDate);
            }
            if (existingTrip.endOdometer > 0) {
                etEndOdo.setText(String.valueOf(existingTrip.endOdometer));
            }
            if (existingTrip.idleDays > 0) {
                etIdleDays.setText(String.valueOf(existingTrip.idleDays));
            }

            List<SalaryService.TripLeg> legs = SalaryService.parseTripLegs(existingTrip);
            if (legs.isEmpty()) {
                addRouteCountryRow(containerRouteCountries, routeRows, "", 0, "");
            } else {
                for (SalaryService.TripLeg leg : legs) {
                    addRouteCountryRow(containerRouteCountries, routeRows, leg.country, leg.days, leg.currency);
                }
            }

            tvDialogHint.setText(existingTrip.isCompleted
                    ? "Рейс завершён. Вы можете отредактировать данные или рассчитать заработок за рейс."
                    : "Рейс в пути. Заполните дату окончания, конечный одометр и дни по странам, чтобы завершить.");

            btnCalcSingleTrip.setVisibility(View.VISIBLE);
            btnCalcSingleTrip.setOnClickListener(v -> showSingleTripCalculationDialog(existingTrip));

            btnAddReceiptInTrip.setVisibility(View.VISIBLE);
            tvTripReceipts.setVisibility(View.VISIBLE);
            updateTripReceiptsText(existingTrip.id, tvTripReceipts);
            btnAddReceiptInTrip.setOnClickListener(v ->
                    showAddReceiptForTripDialog(existingTrip.id, () -> {
                        updateTripReceiptsText(existingTrip.id, tvTripReceipts);
                        loadTrips();
                    })
            );
        }

        setupDynamicHint(tilIdleDays, etIdleDays, "Дней простоя — 0", "Дней простоя");

        AlertDialog.Builder builder = new AlertDialog.Builder(requireContext())
                .setTitle(isEditMode ? "Рейс №" + existingTrip.id : "Новый рейс (старт)")
                .setView(dialogView)
                .setPositiveButton("Сохранить", null)
                .setNegativeButton("Отмена", null);

        if (isEditMode) {
            builder.setNeutralButton("Удалить", (dialog, which) -> {
                db.appDao().deleteReceiptsByTripId(existingTrip.id);
                db.appDao().deleteTrip(existingTrip);
                loadTrips();
                Toast.makeText(requireContext(), "Рейс и все его чеки удалены", Toast.LENGTH_SHORT).show();
            });
        }

        AlertDialog dialog = builder.create();
        dialog.show();

        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String startStr = etStartDate.getText().toString().trim();
            String endStr = etEndDate.getText().toString().trim();
            String endOdoStr = etEndOdo.getText().toString().trim();

            if (startStr.isEmpty()) {
                etStartDate.setError("Выберите дату начала");
                Toast.makeText(requireContext(), "Выберите дату начала рейса", Toast.LENGTH_SHORT).show();
                return;
            }

            int startOdo;
            try {
                startOdo = Integer.parseInt(etStartOdo.getText().toString().trim());
            } catch (NumberFormatException e) {
                etStartOdo.setError("Введите начальный одометр");
                return;
            }

            List<SalaryService.TripLeg> collectedLegs = new ArrayList<>();
            int sumCountryDays = 0;
            for (int i = 0; i < routeRows.size(); i++) {
                RouteCountryRow row = routeRows.get(i);
                int selIdx = row.spinnerCountry.getSelectedItemPosition();
                String selectedCountry = (selIdx >= 0 && selIdx < row.itemsList.size())
                        ? row.itemsList.get(selIdx) : "";
                String daysStr = row.etDays.getText().toString().trim();
                String cCur = CURRENCIES.get(row.spinnerCur.getSelectedItemPosition());

                boolean hasCountry = !selectedCountry.isEmpty() && !ADD_NEW_COUNTRY_OPTION.equals(selectedCountry);
                if (!hasCountry && daysStr.isEmpty()) {
                    continue;
                }
                if (!hasCountry) {
                    Toast.makeText(requireContext(), "Выберите страну для этапа №" + (i + 1), Toast.LENGTH_SHORT).show();
                    return;
                }
                int d = parseDaysSafe(row.etDays);
                if (d < 0) return;

                String role = (i == 0) ? "start" : ((i == routeRows.size() - 1) ? "end" : "mid");
                collectedLegs.add(new SalaryService.TripLeg(role, selectedCountry, d, cCur));
                sumCountryDays += d;
            }

            boolean hasEndDate = !endStr.isEmpty();
            boolean hasEndOdo = !endOdoStr.isEmpty();
            if (hasEndDate != hasEndOdo) {
                if (!hasEndDate) {
                    etEndDate.setError("Укажите дату окончания для завершения");
                } else {
                    etEndOdo.setError("Укажите конечный одометр для завершения");
                }
                Toast.makeText(requireContext(),
                        "Для завершения рейса заполните и дату окончания, и конечный одометр", Toast.LENGTH_LONG).show();
                return;
            }

            Trip trip = isEditMode ? existingTrip : new Trip();
            trip.startDate = startStr;
            trip.startOdometer = startOdo;
            trip.advanceAmount = 0L;
            trip.advanceCurrency = "BYN";

            for (SalaryService.TripLeg leg : collectedLegs) {
                settings.registerCountryIfMissing(leg.country, leg.currency);
            }
            trip.countriesJson = SalaryService.serializeTripLegs(collectedLegs);

            if (!hasEndDate) {
                trip.isCompleted = false;
                trip.endDate = "";
                trip.endOdometer = 0;
                trip.distance = 0;
                trip.russiaDays = 0;
                trip.idleDays = 0;
            } else {
                LocalDate startDate = LocalDate.parse(startStr);
                LocalDate endDate = LocalDate.parse(endStr);
                if (endDate.isBefore(startDate)) {
                    etEndDate.setError("Дата окончания раньше даты начала");
                    Toast.makeText(requireContext(), "Дата окончания не может быть раньше начала", Toast.LENGTH_SHORT).show();
                    return;
                }

                int endOdo;
                try {
                    endOdo = Integer.parseInt(endOdoStr);
                } catch (NumberFormatException e) {
                    etEndOdo.setError("Введите число");
                    return;
                }
                if (endOdo < startOdo) {
                    etEndOdo.setError("Конечный одометр меньше начального");
                    Toast.makeText(requireContext(), "Конечный одометр меньше начального", Toast.LENGTH_SHORT).show();
                    return;
                }

                long totalDays = ChronoUnit.DAYS.between(startDate, endDate) + 1;
                if (collectedLegs.isEmpty()) {
                    Toast.makeText(requireContext(),
                            "Добавьте хотя бы одну страну маршрута и распределите все " + totalDays + " дн. рейса",
                            Toast.LENGTH_LONG).show();
                    return;
                }
                if (sumCountryDays != totalDays) {
                    String diffHint = (sumCountryDays < totalDays)
                            ? ("Не хватает " + (totalDays - sumCountryDays) + " дн.")
                            : ("Лишних " + (sumCountryDays - totalDays) + " дн.");
                    new AlertDialog.Builder(requireContext())
                            .setTitle("Не совпадают дни рейса")
                            .setMessage("Общая длительность рейса по датам: " + totalDays + " дн.\n" +
                                    "Сумма дней по указанным странам: " + sumCountryDays + " дн.\n\n" +
                                    diffHint + ". Поправьте количество дней по странам.")
                            .setPositiveButton("Понятно", null)
                            .show();
                    return;
                }
                int idleDays = 0;
                String idleStr = etIdleDays.getText().toString().trim();
                if (!idleStr.isEmpty()) {
                    try {
                        idleDays = Integer.parseInt(idleStr);
                    } catch (NumberFormatException e) {
                        etIdleDays.setError("Введите число");
                        return;
                    }
                }
                if (idleDays < 0 || idleDays > totalDays) {
                    etIdleDays.setError("От 0 до " + totalDays + " дн.");
                    Toast.makeText(requireContext(), "Дней простоя не может быть больше длительности рейса", Toast.LENGTH_SHORT).show();
                    return;
                }
                trip.isCompleted = true;
                trip.endDate = endStr;
                trip.endOdometer = endOdo;
                trip.distance = endOdo - startOdo;
                trip.idleDays = idleDays;
                trip.russiaDays = 0;
            }
            if (isEditMode) {
                db.appDao().updateTrip(trip);
                Toast.makeText(requireContext(), trip.isCompleted ? "Рейс завершён и сохранён!" : "Рейс обновлён!", Toast.LENGTH_SHORT).show();
            } else {
                db.appDao().insertTrip(trip);
                Toast.makeText(requireContext(), trip.isCompleted ? "Рейс сохранён!" : "Рейс открыт (В пути)!", Toast.LENGTH_SHORT).show();
            }
            loadTrips();
            dialog.dismiss();
        });
    }

    private void addRouteCountryRow(LinearLayout container, List<RouteCountryRow> rowsList,
                                    String prefillCountry, int prefillDays, String prefillCurrency) {
        LinearLayout rowLayout = new LinearLayout(requireContext());
        rowLayout.setOrientation(LinearLayout.HORIZONTAL);
        rowLayout.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowParams.topMargin = 10;
        rowLayout.setLayoutParams(rowParams);
        Spinner spCountry = new Spinner(requireContext());
        LinearLayout.LayoutParams spCountryParams = new LinearLayout.LayoutParams(0, 120, 1.5f);
        spCountry.setLayoutParams(spCountryParams);
        EditText etDays = new EditText(requireContext());
        etDays.setHint("Дни");
        etDays.setInputType(InputType.TYPE_CLASS_NUMBER);
        if (prefillDays > 0) etDays.setText(String.valueOf(prefillDays));
        LinearLayout.LayoutParams daysParams = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.65f);
        daysParams.leftMargin = 8;
        etDays.setLayoutParams(daysParams);
        Spinner spCur = new Spinner(requireContext());
        LinearLayout.LayoutParams curParams = new LinearLayout.LayoutParams(190, 120);
        curParams.leftMargin = 6;
        spCur.setLayoutParams(curParams);
        setupCurrencySpinner(spCur, prefillCurrency.isEmpty() ? "EUR" : prefillCurrency);
        Button btnRemove = new Button(requireContext());
        btnRemove.setText("✕");
        LinearLayout.LayoutParams btnParams = new LinearLayout.LayoutParams(96, 96);
        btnParams.leftMargin = 4;
        btnRemove.setLayoutParams(btnParams);
        RouteCountryRow rowObj = new RouteCountryRow();
        rowObj.rootView = rowLayout;
        rowObj.spinnerCountry = spCountry;
        rowObj.etDays = etDays;
        rowObj.spinnerCur = spCur;
        rowObj.itemsList = new ArrayList<>();
        refreshCountrySpinnerItems(rowObj, prefillCountry, !prefillCurrency.isEmpty());
        final boolean[] isInitialBind = {true};
        spCountry.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int position, long id) {
                if (isInitialBind[0]) {
                    isInitialBind[0] = false;
                    return;
                }
                String chosen = rowObj.itemsList.get(position);
                if (ADD_NEW_COUNTRY_OPTION.equals(chosen)) {
                    showQuickAddCountryDialog(newCountryName -> {
                        for (RouteCountryRow r : rowsList) {
                            String keep = (r == rowObj) ? newCountryName : r.lastValidCountry;
                            refreshCountrySpinnerItems(r, keep, false);
                        }
                    }, () -> refreshCountrySpinnerItems(rowObj, rowObj.lastValidCountry, true));
                } else {
                    rowObj.lastValidCountry = chosen;
                    String defaultCur = findCurrencyForCountry(chosen);
                    if (!defaultCur.isEmpty()) {
                        setupCurrencySpinner(spCur, defaultCur);
                    }
                }
            }
            @Override
            public void onNothingSelected(AdapterView<?> parent) {
            }
        });
        btnRemove.setOnClickListener(v -> {
            if (rowsList.size() <= 1) {
                Toast.makeText(requireContext(), "В маршруте должна быть хотя бы одна строка", Toast.LENGTH_SHORT).show();
                return;
            }
            container.removeView(rowLayout);
            rowsList.remove(rowObj);
        });
        rowLayout.addView(spCountry);
        rowLayout.addView(etDays);
        rowLayout.addView(spCur);
        rowLayout.addView(btnRemove);
        container.addView(rowLayout);
        rowsList.add(rowObj);
    }
    private void refreshCountrySpinnerItems(RouteCountryRow rowObj, String selectCountry, boolean keepCurrentCurrency) {
        List<String> names = settings.getSavedCountryNames();
        if (selectCountry != null && !selectCountry.isEmpty() && !ADD_NEW_COUNTRY_OPTION.equals(selectCountry)) {
            boolean exists = false;
            for (String n : names) {
                if (n.equalsIgnoreCase(selectCountry)) {
                    exists = true;
                    break;
                }
            }
            if (!exists) names.add(selectCountry);
        }
        names.add(ADD_NEW_COUNTRY_OPTION);
        rowObj.itemsList.clear();
        rowObj.itemsList.addAll(names);
        ArrayAdapter adapter = new ArrayAdapter<>(requireContext(),
                android.R.layout.simple_spinner_item, rowObj.itemsList);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        rowObj.spinnerCountry.setAdapter(adapter);
        int targetIdx = 0;
        if (selectCountry != null && !selectCountry.isEmpty()) {
            for (int i = 0; i < rowObj.itemsList.size(); i++) {
                if (rowObj.itemsList.get(i).equalsIgnoreCase(selectCountry)) {
                    targetIdx = i;
                    break;
                }
            }
        }
        rowObj.spinnerCountry.setSelection(targetIdx);
        if (targetIdx < rowObj.itemsList.size() - 1) {
            String activeCountry = rowObj.itemsList.get(targetIdx);
            rowObj.lastValidCountry = activeCountry;
            if (!keepCurrentCurrency) {
                String defCur = findCurrencyForCountry(activeCountry);
                if (!defCur.isEmpty()) {
                    setupCurrencySpinner(rowObj.spinnerCur, defCur);
                }
            }
        }
    }
    private String findCurrencyForCountry(String countryName) {
        for (SettingsManager.CountryRate rate : settings.getAllCountryRates()) {
            if (rate.country.equalsIgnoreCase(countryName)) {
                return rate.currency;
            }
        }
        return "";
    }
    private interface OnCountryAddedCallback {
        void onAdded(String countryName);
    }
    private void showQuickAddCountryDialog(OnCountryAddedCallback onAdded, Runnable onCancel) {
        LinearLayout layout = new LinearLayout(requireContext());
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(48, 32, 48, 12);
        EditText etName = new EditText(requireContext());
        etName.setHint("Название страны (напр. Польша)");
        layout.addView(etName);
        LinearLayout row = new LinearLayout(requireContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        EditText etRate = new EditText(requireContext());
        etRate.setHint("Суточные в день");
        etRate.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        etRate.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Spinner spCur = new Spinner(requireContext());
        setupCurrencySpinner(spCur, "EUR");
        row.addView(etRate);
        row.addView(spCur);
        layout.addView(row);
        new AlertDialog.Builder(requireContext())
                .setTitle("Новая страна в справочник")
                .setView(layout)
                .setCancelable(false)
                .setPositiveButton("Добавить", (d, w) -> {
                    String name = etName.getText().toString().trim();
                    String rateStr = etRate.getText().toString().trim().replace(",", ".");
                    if (name.isEmpty()) {
                        Toast.makeText(requireContext(), "Введите название страны", Toast.LENGTH_SHORT).show();
                        onCancel.run();
                        return;
                    }
                    long kopecks = 0L;
                    if (!rateStr.isEmpty()) {
                        try {
                            kopecks = Math.round(Double.parseDouble(rateStr) * 100);
                        } catch (Exception ignored) {
                        }
                    }
                    String cur = CURRENCIES.get(spCur.getSelectedItemPosition());
                    settings.setCountryDailyRate(name, cur, kopecks);
                    onAdded.onAdded(name);
                })
                .setNegativeButton("Отмена", (d, w) -> onCancel.run())
                .show();
    }
    private int parseDaysSafe(EditText et) {
        String s = et.getText().toString().trim();
        if (s.isEmpty()) return 0;
        try {
            int val = Integer.parseInt(s);
            if (val < 0) {
                et.setError("Не может быть < 0");
                return -1;
            }
            return val;
        } catch (NumberFormatException e) {
            et.setError("Введите число");
            return -1;
        }
    }
    private void showSingleTripCalculationDialog(Trip trip) {
        String targetCur = settings.getSelectedSalaryCurrency();
        SalaryService.SalaryBreakdown res = salaryService.calculateForSingleTrip(trip, targetCur);
        String message = String.format(Locale.getDefault(),
                "Период: %s\nПробег: %d км | Оплачиваемый простой: %d дн.\n\n%s\n\nИТОГО ЗА РЕЙС: %.2f %s",
                trip.isCompleted ? (trip.startDate + " — " + trip.endDate) : ("с " + trip.startDate + " (в пути)"),
                res.totalDistance,
                res.paidIdleDays,
                res.detailsText,
                res.totalKopecks / 100.0,
                res.targetCurrency
        );
        new AlertDialog.Builder(requireContext())
                .setTitle("Расчёт за рейс №" + trip.id)
                .setMessage(message)
                .setPositiveButton("Закрыть", null)
                .show();
    }
    private void showAddReceiptForTripDialog(long tripId, Runnable onSavedCallback) {
        View rView = LayoutInflater.from(requireContext()).inflate(R.layout.dialog_add_receipt, null);
        Spinner spinnerCategory = rView.findViewById(R.id.spinner_receipt_category);
        Button btnAddCategory = rView.findViewById(R.id.btn_add_receipt_category);
        Button btnRemoveCategory = rView.findViewById(R.id.btn_remove_receipt_category);
        EditText etItemName = rView.findViewById(R.id.et_item_name);
        EditText etDate = rView.findViewById(R.id.et_receipt_date);
        EditText etAmount = rView.findViewById(R.id.et_receipt_amount);
        Spinner spinnerCurrency = rView.findViewById(R.id.spinner_receipt_currency);
        TextView tvTripInfo = rView.findViewById(R.id.tv_receipt_trip_info);
        setupReceiptCategorySpinner(spinnerCategory, btnAddCategory, btnRemoveCategory, etItemName, "");
        setupCurrencySpinner(spinnerCurrency, "BYN");
        tvTripInfo.setText("Привязка: к рейсу №" + tripId);
        etDate.setOnClickListener(v -> {
            etDate.setError(null);
            pickDate(etDate);
        });
        AlertDialog rDialog = new AlertDialog.Builder(requireContext())
                .setTitle("Новый чек к рейсу №" + tripId)
                .setView(rView)
                .setPositiveButton("Сохранить чек", null)
                .setNegativeButton("Отмена", null)
                .create();
        rDialog.show();
        rDialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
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
            Trip targetTrip = db.appDao().getTripById(tripId);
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
            Receipt receipt = new Receipt();
            receipt.tripId = tripId;
            receipt.itemName = name;
            receipt.date = dateStr;
            receipt.amount = amountKopecks;
            receipt.currency = CURRENCIES.get(spinnerCurrency.getSelectedItemPosition());
            db.appDao().insertReceipt(receipt);
            Toast.makeText(requireContext(), "Чек добавлен к рейсу!", Toast.LENGTH_SHORT).show();
            onSavedCallback.run();
            rDialog.dismiss();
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
    private void updateTripReceiptsText(long tripId, TextView tvTarget) {
        List<Receipt> receipts = db.appDao().getReceiptsByTripId(tripId);
        if (receipts.isEmpty()) {
            tvTarget.setText("Чеки по рейсу: пока нет");
            return;
        }
        StringBuilder sb = new StringBuilder("Привязанные чеки (" + receipts.size() + " шт.):\n");
        for (Receipt r : receipts) {
            String cur = (r.currency == null || r.currency.isEmpty()) ? "BYN" : r.currency;
            sb.append(String.format(Locale.getDefault(), "• %s (%s): %.2f %s\n",
                    r.itemName, r.date, r.amount / 100.0, cur));
        }
        tvTarget.setText(sb.toString().trim());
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
    private void setupDynamicHint(TextInputLayout til, EditText et, String zeroHint, String activeHint) {
        et.setOnFocusChangeListener((v, hasFocus) -> {
            if (hasFocus) {
                til.setHint(activeHint);
            } else {
                String val = et.getText().toString().trim();
                til.setHint((val.isEmpty() || "0".equals(val)) ? zeroHint : activeHint);
            }
        });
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