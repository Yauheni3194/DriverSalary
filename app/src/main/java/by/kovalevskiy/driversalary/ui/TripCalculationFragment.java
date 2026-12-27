package by.kovalevskiy.driversalary.ui;

import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.DialogFragment;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import by.kovalevskiy.driversalary.R;
import by.kovalevskiy.driversalary.data.dao.AppDao;
import by.kovalevskiy.driversalary.data.db.AppDatabase;
import by.kovalevskiy.driversalary.data.entity.Receipt;
import by.kovalevskiy.driversalary.data.entity.Trip;
import by.kovalevskiy.driversalary.databinding.FragmentTripCalculationBinding;
import by.kovalevskiy.driversalary.service.SalaryService;
import by.kovalevskiy.driversalary.service.SettingsManager;

public class TripCalculationFragment extends DialogFragment {

    private static final String ARG_TRIP_ID = "arg_trip_id";
    private static final String ARG_CURRENCY = "arg_currency";

    private FragmentTripCalculationBinding binding;
    private AppDao dao;
    private SettingsManager settingsManager;
    private SalaryService salaryService;

    private Trip trip;
    private String targetCurrency;
    private SalaryService.SalaryBreakdown breakdown;

    public static TripCalculationFragment newInstance(long tripId, @Nullable String currency) {
        TripCalculationFragment f = new TripCalculationFragment();
        Bundle args = new Bundle();
        args.putLong(ARG_TRIP_ID, tripId);
        if (currency != null) args.putString(ARG_CURRENCY, currency);
        f.setArguments(args);
        return f;
    }

    @Override
    public void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setStyle(DialogFragment.STYLE_NORMAL, R.style.Theme_DriverSalary);
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentTripCalculationBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        dao = AppDatabase.getInstance(requireContext()).appDao();
        settingsManager = new SettingsManager(requireContext());
        salaryService = new SalaryService(dao, settingsManager);

        binding.btnTripCalcBack.setOnClickListener(v -> dismiss());

        long tripId = getArguments() != null ? getArguments().getLong(ARG_TRIP_ID, 0L) : 0L;
        String argCur = getArguments() != null ? getArguments().getString(ARG_CURRENCY) : null;
        targetCurrency = (argCur != null && !argCur.isEmpty())
                ? argCur
                : settingsManager.getSelectedSalaryCurrency();

        trip = dao.getTripById(tripId);
        if (trip == null) {
            Toast.makeText(requireContext(), "Рейс не найден", Toast.LENGTH_SHORT).show();
            dismiss();
            return;
        }

        breakdown = salaryService.calculateForSingleTrip(trip, targetCurrency);
        bindUi();
    }

    private void bindUi() {
        binding.tvTripCalcHeader.setText("Расчёт: Рейс №" + trip.getDisplayNumber());

        String periodText = trip.isCompleted
                ? (trip.startDate + " — " + trip.endDate)
                : ("с " + trip.startDate + " (в пути)");
        binding.tvTripCalcPeriod.setText("Период: " + periodText);

        String routeSummary = !breakdown.tripReports.isEmpty()
                ? breakdown.tripReports.get(0).routeSummary
                : "Маршрут не указан";
        binding.tvTripCalcRoute.setText("Маршрут: " + routeSummary);

        if (trip.isCompleted) {
            binding.tvTripCalcStats.setText(String.format(Locale.US,
                    "Пробег: %d км (одометр: %d — %d) | Простой: %d дн.",
                    breakdown.totalDistance, trip.startOdometer, trip.endOdometer, trip.idleDays));
        } else {
            binding.tvTripCalcStats.setText(String.format(Locale.US,
                    "Начальный одометр: %d км | Простой: %d дн.",
                    trip.startOdometer, trip.idleDays));
        }

        binding.tvTripCalcCurrency.setText("Валюта расчёта: " + targetCurrency);

        renderItems();

        binding.tvTripCalcTotal.setText(String.format(Locale.US,
                "ИТОГО ЗА РЕЙС: %.2f %s", breakdown.totalKopecks / 100.0, targetCurrency));

        binding.btnTripCalcShare.setOnClickListener(v -> {
            String reportText = SalaryService.buildSingleTripShareableText(trip, breakdown);
            Intent sendIntent = new Intent(Intent.ACTION_SEND);
            sendIntent.setType("text/plain");
            sendIntent.putExtra(Intent.EXTRA_SUBJECT, "Отчёт по рейсу №" + trip.getDisplayNumber());
            sendIntent.putExtra(Intent.EXTRA_TEXT, reportText);
            startActivity(Intent.createChooser(sendIntent, "Отправить отчёт по рейсу..."));
        });
    }

    private void renderItems() {
        LinearLayout container = binding.layoutTripCalcItems;
        container.removeAllViews();

        if (breakdown.items.isEmpty()) {
            TextView tvEmpty = new TextView(requireContext());
            tvEmpty.setText("Нет начислений по этому рейсу");
            tvEmpty.setTextColor(Color.parseColor("#757575"));
            container.addView(tvEmpty);
            return;
        }

        float density = getResources().getDisplayMetrics().density;
        int padH = (int) (10 * density);
        int padV = (int) (8 * density);
        int marginB = (int) (6 * density);

        for (SalaryService.BreakdownItem item : breakdown.items) {
            LinearLayout cell = new LinearLayout(requireContext());
            cell.setOrientation(LinearLayout.HORIZONTAL);
            cell.setGravity(Gravity.CENTER_VERTICAL);
            cell.setPadding(padH, padV, padH, padV);

            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(8 * density);
            if (item.isDeduction) {
                bg.setColor(Color.parseColor("#FFEBEE"));
                bg.setStroke((int) density, Color.parseColor("#FFCDD2"));
            } else if (item.isBonus) {
                bg.setColor(Color.parseColor("#E8F5E9"));
                bg.setStroke((int) density, Color.parseColor("#C8E6C9"));
            } else {
                bg.setColor(Color.parseColor("#F5F7FA"));
                bg.setStroke((int) density, Color.parseColor("#E0E4E8"));
            }
            cell.setBackground(bg);

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = marginB;
            cell.setLayoutParams(lp);

            LinearLayout leftCol = new LinearLayout(requireContext());
            leftCol.setOrientation(LinearLayout.VERTICAL);
            leftCol.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView tvName = new TextView(requireContext());
            tvName.setText(item.isReceiptsItem ? (item.title + " 🔍") : item.title);
            tvName.setTextSize(14f);
            tvName.setTypeface(null, Typeface.BOLD);
            tvName.setTextColor(Color.parseColor("#212121"));

            TextView tvSub = new TextView(requireContext());
            tvSub.setText(item.isReceiptsItem ? (item.subtitle + " (нажмите, чтобы открыть)") : item.subtitle);
            tvSub.setTextSize(12f);
            tvSub.setTextColor(item.isReceiptsItem ? Color.parseColor("#1565C0") : Color.parseColor("#616161"));

            leftCol.addView(tvName);
            leftCol.addView(tvSub);

            TextView tvAmount = new TextView(requireContext());
            String sign = item.isDeduction ? "−" : "+";
            tvAmount.setText(String.format(Locale.US, "%s%.2f %s",
                    sign, item.amountKopecks / 100.0, targetCurrency));
            tvAmount.setTextSize(15f);
            tvAmount.setTypeface(null, Typeface.BOLD);
            tvAmount.setTextColor(item.isDeduction ? Color.parseColor("#C62828") : Color.parseColor("#1B5E20"));

            cell.addView(leftCol);
            cell.addView(tvAmount);

            if (item.isReceiptsItem) {
                cell.setOnClickListener(v -> showTripReceiptsListDialog());
            }

            container.addView(cell);
        }
    }

    private void showTripReceiptsListDialog() {
        List<Receipt> all = dao.getReceiptsByTripId(trip.id);
        List<Receipt> list = new ArrayList<Receipt>();
        for (Receipt r : all) {
            if (r.entryType == Receipt.TYPE_RECEIPT) {
                list.add(r);
            }
        }
        if (list.isEmpty()) {
            Toast.makeText(requireContext(), "Чеков по этому рейсу нет", Toast.LENGTH_SHORT).show();
            return;
        }
        StringBuilder sb = new StringBuilder();
        for (Receipt r : list) {
            String rCur = (r.currency == null || r.currency.isEmpty()) ? "BYN" : r.currency;
            long inTarget = settingsManager.convertKopecks(r.amount, rCur, targetCurrency);
            if (rCur.equalsIgnoreCase(targetCurrency)) {
                sb.append(String.format(Locale.US, "• %s (%s): %.2f %s\n",
                        r.itemName, r.date, r.amount / 100.0, rCur));
            } else {
                sb.append(String.format(Locale.US, "• %s (%s): %.2f %s (≈ %.2f %s)\n",
                        r.itemName, r.date, r.amount / 100.0, rCur, inTarget / 100.0, targetCurrency));
            }
        }
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle("Чеки по рейсу №" + trip.getDisplayNumber())
                .setMessage(sb.toString().trim())
                .setPositiveButton("Закрыть", null)
                .show();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
