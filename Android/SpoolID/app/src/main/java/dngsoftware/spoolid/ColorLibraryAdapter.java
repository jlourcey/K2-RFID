package dngsoftware.spoolid;

import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.List;

/** Rows for the colour library list: a swatch, the colour name, and brand · material · #hex. */
public class ColorLibraryAdapter extends RecyclerView.Adapter<ColorLibraryAdapter.Holder> {

    public interface OnPick {
        void onPick(FilamentColors.Entry entry);
    }

    private List<FilamentColors.Entry> items = new ArrayList<>();
    private final OnPick onPick;

    public ColorLibraryAdapter(OnPick onPick) {
        this.onPick = onPick;
    }

    @SuppressWarnings("NotifyDataSetChanged")
    public void setItems(List<FilamentColors.Entry> list) {
        items = list;
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View v = LayoutInflater.from(parent.getContext()).inflate(R.layout.item_color, parent, false);
        return new Holder(v);
    }

    @Override
    public void onBindViewHolder(@NonNull Holder h, int position) {
        FilamentColors.Entry e = items.get(position);
        h.name.setText(e.name);

        StringBuilder detail = new StringBuilder();
        if (!e.brand.isEmpty()) detail.append(e.brand).append(" · ");
        if (!e.materials.isEmpty()) detail.append(e.materials).append(" · ");
        detail.append('#').append(e.hex);
        h.detail.setText(detail);

        GradientDrawable swatch = new GradientDrawable();
        swatch.setShape(GradientDrawable.OVAL);
        swatch.setColor(Color.parseColor("#" + e.hex));
        swatch.setStroke(2, Color.GRAY);   // keeps white / very light colours visible
        h.swatch.setBackground(swatch);

        // Screen readers announce e.g. "Mint Green, JAYO, PETG, hex 7FFFD4".
        h.itemView.setContentDescription(e.name + ", " + detail.toString().replace(" · ", ", ").replace("#", "hex "));
        h.itemView.setOnClickListener(v -> onPick.onPick(e));
    }

    @Override
    public int getItemCount() {
        return items.size();
    }

    static class Holder extends RecyclerView.ViewHolder {
        final View swatch;
        final TextView name, detail;

        Holder(View v) {
            super(v);
            swatch = v.findViewById(R.id.swatch);
            name = v.findViewById(R.id.colorname);
            detail = v.findViewById(R.id.colordetail);
        }
    }
}
