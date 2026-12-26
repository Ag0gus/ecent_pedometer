package ru.shagometr.app.ui;

import android.content.Context;
import android.widget.ArrayAdapter;
import android.widget.Filter;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Адаптер для выпадающего списка, который никогда не фильтрует варианты.
 *
 * AutoCompleteTextView при показе списка передаёт в фильтр текущий текст поля
 * («5 минут») и стандартный ArrayAdapter оставляет только совпавшие строки.
 * В результате пользователь видел один пункт, а позиция 0 превращалась в «1 минуту».
 * Здесь список всегда остаётся полным и порядок позиций стабильным.
 */
public final class NoFilterArrayAdapter extends ArrayAdapter<String> {
    private final List<String> allItems;

    public NoFilterArrayAdapter(Context context, int resource, List<String> items) {
        super(context, resource, new ArrayList<>(items));
        this.allItems = Collections.unmodifiableList(new ArrayList<>(items));
    }

    @Override
    public int getCount() {
        return allItems.size();
    }

    @Override
    public String getItem(int position) {
        return allItems.get(position);
    }

    @Override
    public long getItemId(int position) {
        return position;
    }

    @NonNull
    @Override
    public Filter getFilter() {
        return new Filter() {
            @Override
            protected FilterResults performFiltering(CharSequence constraint) {
                FilterResults results = new FilterResults();
                results.values = new ArrayList<>(allItems);
                results.count = allItems.size();
                return results;
            }

            @SuppressWarnings("unchecked")
            @Override
            protected void publishResults(CharSequence constraint, FilterResults results) {
                // Список всегда полный: фильтрация AutoCompleteTextView не должна скрывать варианты.
                if (results != null && results.count > 0) {
                    notifyDataSetChanged();
                } else {
                    notifyDataSetInvalidated();
                }
            }
        };
    }
}
