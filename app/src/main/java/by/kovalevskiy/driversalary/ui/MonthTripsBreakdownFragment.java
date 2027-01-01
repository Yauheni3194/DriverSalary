package by.kovalevskiy.driversalary.ui;

import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.DialogFragment;

import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

import by.kovalevskiy.driversalary.R;
import by.kovalevskiy.driversalary.data.dao.AppDao;
import by.kovalevskiy.driversalary.data.db.AppDatabase;
import by.kovalevskiy.driversalary.data.entity.Trip;
import by.kovalevskiy.driversalary.databinding.FragmentMonthTripsBreakdownBinding;
import by.kovalevskiy.driversalary.service.SalaryService;
import by.kovalevskiy.driversalary.service.SettingsManager;

public class MonthTripsBreakdownFragment extends DialogFragment {

    private static final String ARG_YEAR_MONTH = "arg_year_month";
    private static final String ARG_CURRENCY = "arg_currency";

    private FragmentMonthTripsBreakdownBinding binding;
    private String yearMonthStr;
    private String targetCurrency;

    public static MonthTripsBreakdownFragment newInstance(String yearMonth, String currency) {
        MonthTripsBreakdownFragment f = new MonthTripsBreakdownFragment();
        Bundle args = new Bundle();
        args.putString(ARG_YEAR_MONTH, yearMonth);
        args.putString(ARG_CURRENCY, currency);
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
        binding = FragmentMonthTripsBreakdownBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        binding.btnMonthTripsBack.setOnClickListener(v -> dismiss());

        yearMonthStr = getArguments() != null ? getArguments().getString(ARG_YEAR_MONTH, "") : "";
        targetCurrency = getArguments() != null ? getArguments().getString(ARG_CURRENCY, "BYN") : "BYN";

        if (yearMonthStr.isEmpty()) {
            dismiss();
            return;
        }

        binding.tvMonthTripsTitle.setText("Рейсы: " + formatMonthRu(yearMonthStr));

        AppDao dao = AppDatabase.getInstance(requireContext()).appDao();
        SettingsManager settings = new SettingsManager(requireContext());
        SalaryService salaryService = new SalaryService(dao, settings);

        binding.layoutMonthTripsList.removeAllViews();
        boolean hasAnyCards = false;

        Trip activeTrip = dao.getActiveTrip();
        boolean hasActiveTripInMonth = (activeTrip != null
                && activeTrip.startDate != null
                && activeTrip.startDate.length() >= 7
                && yearMonthStr.equals(activeTrip.startDate.substring(0, 7)));

        if (hasActiveTripInMonth) {
            SalaryService.SalaryBreakdown activeSingle = salaryService.calculateForSingleTrip(activeTrip, targetCurrency);
            SalaryService.TripReportItem activeItem = !activeSingle.tripReports.isEmpty()
                    ? activeSingle.tripReports.get(0)
                    : null;

            if (activeItem != null) {
                hasAnyCards = true;
                float density = getResources().getDisplayMetrics().density;
                int pad = (int) (14 * density);

                LinearLayout activeCard = new LinearLayout(requireContext());
                activeCard.setOrientation(LinearLayout.VERTICAL);
                activeCard.setPadding(pad, pad, pad, pad);

                GradientDrawable bg = new GradientDrawable();
                bg.setCornerRadius(12 * density);
                bg.setColor(Color.parseColor("#FFEBEE"));
                bg.setStroke(Math.max(2, (int) (1.5f * density)), Color.parseColor("#EF9A9A"));
                activeCard.setBackground(bg);

                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.bottomMargin = (int) (10 * density);
                activeCard.setLayoutParams(lp);

                TextView tvHeader = new TextView(requireContext());
                tvHeader.setText("🚛 Рейс №" + activeItem.tripDisplayNumber + " — В ПУТИ (открыть / завершить →)");
                tvHeader.setTextSize(15f);
                tvHeader.setTypeface(null, Typeface.BOLD);
                tvHeader.setTextColor(Color.parseColor("#C62828"));

                TextView tvSub = new TextView(requireContext());
                tvSub.setText(String.format(Locale.US,
                        "Период: %s\nМаршрут: %s\nПредварительно начислено: %.2f %s",
                        activeItem.periodText,
                        activeItem.routeSummary,
                        activeItem.tripNetKopecks / 100.0,
                        targetCurrency));
                tvSub.setTextSize(13.5f);
                tvSub.setTextColor(Color.parseColor("#424242"));
                tvSub.setPadding(0, (int) (6 * density), 0, 0);

                activeCard.addView(tvHeader);
                activeCard.addView(tvSub);

                activeCard.setOnClickListener(v -> {
                    getParentFragmentManager().setFragmentResult("close_salary_calc_dialog", new Bundle());
                    getParentFragmentManager().setFragmentResult("switch_tab_to_trips", new Bundle());
                    Bundle req = new Bundle();
                    req.putLong("open_trip_id", activeTrip.id);
                    getParentFragmentManager().setFragmentResult("open_active_trip_from_salary", req);
                    dismiss();
                });

                binding.layoutMonthTripsList.addView(activeCard);
            }
        }
        try {
            SalaryService.SalaryBreakdown breakdown = salaryService.calculateForMonth(yearMonthStr, targetCurrency, true, null);
            renderTrips(breakdown, hasAnyCards);
        } catch (Exception e) {
            Toast.makeText(requireContext(), e.getMessage(), Toast.LENGTH_LONG).show();
            dismiss();
        }
    }

    private void renderTrips(SalaryService.SalaryBreakdown breakdown, boolean hasActiveTripCard) {
        LinearLayout container = binding.layoutMonthTripsList;

        if (breakdown.tripReports.isEmpty() && !hasActiveTripCard) {
            binding.tvMonthTripsEmpty.setVisibility(View.VISIBLE);
            return;
        }
        binding.tvMonthTripsEmpty.setVisibility(View.GONE);

        float density = getResources().getDisplayMetrics().density;
        int pad = (int) (12 * density);
        int marginB = (int) (8 * density);

        for (SalaryService.TripReportItem tr : breakdown.tripReports) {
            LinearLayout card = new LinearLayout(requireContext());
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(pad, pad, pad, pad);

            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(10 * density);
            bg.setColor(Color.parseColor("#F0F7FF"));
            bg.setStroke((int) density, Color.parseColor("#BBDEFB"));
            card.setBackground(bg);

            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = marginB;
            card.setLayoutParams(lp);

            TextView tvHeader = new TextView(requireContext());
            tvHeader.setText(String.format(Locale.US, "Рейс №%s (%s) — %.2f %s  📤",
                    tr.tripDisplayNumber, tr.periodText, tr.tripNetKopecks / 100.0, breakdown.targetCurrency));
            tvHeader.setTextSize(15f);
            tvHeader.setTypeface(null, Typeface.BOLD);
            tvHeader.setTextColor(Color.parseColor("#0D47A1"));

            TextView tvBody = new TextView(requireContext());
            StringBuilder bodySb = new StringBuilder();
            bodySb.append("Маршрут: ").append(tr.routeSummary).append("\n");
            bodySb.append(String.format(Locale.US, "Пробег: %d км | Простой: %d дн.", tr.distance, tr.idleDays));
            if (tr.receiptsPayKopecks > 0) {
                bodySb.append(String.format(Locale.US, " | Чеки: +%.2f %s",
                        tr.receiptsPayKopecks / 100.0, breakdown.targetCurrency));
            }
            tvBody.setText(bodySb.toString());
            tvBody.setTextSize(13f);
            tvBody.setTextColor(Color.parseColor("#424242"));
            tvBody.setPadding(0, (int) (4 * density), 0, 0);

            card.addView(tvHeader);
            card.addView(tvBody);

            card.setOnClickListener(v -> {
                TripCalculationFragment frag = TripCalculationFragment.newInstance(tr.tripId, targetCurrency);
                frag.show(getParentFragmentManager(), "trip_calculation");
            });

            container.addView(card);
        }
    }
    private String formatMonthRu(String ymStr) {
        try {
            YearMonth ym = YearMonth.parse(ymStr);
            DateTimeFormatter fmt = DateTimeFormatter.ofPattern("LLLL yyyy", new Locale("ru"));
            String raw = ym.format(fmt);
            return raw.substring(0, 1).toUpperCase(Locale.getDefault()) + raw.substring(1);
        } catch (Exception e) {
            return ymStr;
        }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
