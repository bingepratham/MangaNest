package com.example.manhwanest;

import android.app.Activity;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Bundle;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import androidx.appcompat.app.AlertDialog;
import com.example.manhwanest.download.DownloadStorage;
import java.util.ArrayList;
import java.util.List;

/** Download manager for completed offline manga chapters and anime episodes. */
public class DownloadLibraryActivity extends Activity {
    private String type = DownloadStorage.TYPE_MANGA;
    private LinearLayout list;
    private TextView count;
    private final List<Row> rows = new ArrayList<>();
    private Button mangaTab, animeTab;
    private boolean downloadsReceiverRegistered = false;

    private final BroadcastReceiver downloadsChangedReceiver = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            render();
        }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout page = new LinearLayout(this); page.setOrientation(LinearLayout.VERTICAL); page.setPadding(dp(18),dp(18),dp(18),dp(12)); page.setBackgroundColor(0xFF0A0A0A);
        TextView title = text("Downloads",22,0xFFF5F5F5); title.setTypeface(null,1); page.addView(title);
        TextView subtitle = text("Manage your offline chapters and episodes",13,0xFFAAAAAA); page.addView(subtitle);
        LinearLayout tabs = new LinearLayout(this); tabs.setOrientation(LinearLayout.HORIZONTAL); tabs.setPadding(0,dp(16),0,dp(12));
        mangaTab = button("Manga"); animeTab = button("Anime"); tabs.addView(mangaTab,new LinearLayout.LayoutParams(0,dp(42),1)); tabs.addView(animeTab,new LinearLayout.LayoutParams(0,dp(42),1)); page.addView(tabs);
        LinearLayout actions = new LinearLayout(this); actions.setGravity(Gravity.CENTER_VERTICAL); count=text("0 downloads",13,0xFFAAAAAA); actions.addView(count,new LinearLayout.LayoutParams(0,dp(42),1));
        Button selectAll=button("Select all"); Button delete=button("Delete selected"); actions.addView(selectAll); actions.addView(delete); page.addView(actions);
        ScrollView scroll=new ScrollView(this); list=new LinearLayout(this); list.setOrientation(LinearLayout.VERTICAL); scroll.addView(list); page.addView(scroll,new LinearLayout.LayoutParams(-1,0,1)); setContentView(page);
        mangaTab.setOnClickListener(v->switchType(DownloadStorage.TYPE_MANGA)); animeTab.setOnClickListener(v->switchType(DownloadStorage.TYPE_ANIME));
        selectAll.setOnClickListener(v->{ boolean all=!rows.isEmpty() && rows.stream().allMatch(r->r.check.isChecked()); for(Row r:rows) r.check.setChecked(!all); });
        delete.setOnClickListener(v->confirmDeleteSelected()); render();
    }
    @Override protected void onStart() {
        super.onStart();
        IntentFilter filter = new IntentFilter(com.example.manhwanest.download.MangaDownloadService.ACTION_DOWNLOADS_CHANGED);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(downloadsChangedReceiver, filter, Context.RECEIVER_NOT_EXPORTED);
        } else {
            registerReceiver(downloadsChangedReceiver, filter);
        }
        downloadsReceiverRegistered = true;
        render(); // Re-scan storage every time the Profile Downloads screen is opened.
    }

    @Override protected void onResume() {
        super.onResume();
        render();
    }

    @Override protected void onStop() {
        if (downloadsReceiverRegistered) {
            unregisterReceiver(downloadsChangedReceiver);
            downloadsReceiverRegistered = false;
        }
        super.onStop();
    }

    private void switchType(String next){ type=next; render(); }
    private void render(){
        rows.clear(); list.removeAllViews();
        boolean manga=type.equals(DownloadStorage.TYPE_MANGA); mangaTab.setTextColor(manga?0xFFFF6A00:0xFFF5F5F5); animeTab.setTextColor(!manga?0xFFFF6A00:0xFFF5F5F5);
        List<DownloadStorage.DownloadItem> items=DownloadStorage.list(this,type); count.setText(items.size()+ (manga?" downloaded chapters":" downloaded episodes"));
        if(items.isEmpty()){ TextView empty=text(manga?"No downloaded manga chapters yet":"No downloaded anime episodes yet",14,0xFF999999); empty.setGravity(Gravity.CENTER); empty.setPadding(0,dp(44),0,dp(44)); list.addView(empty); return; }
        for(DownloadStorage.DownloadItem item:items){
            LinearLayout row=new LinearLayout(this); row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(dp(10),dp(10),dp(8),dp(10)); row.setBackgroundColor(0xFF171717);
            CheckBox check=new CheckBox(this); check.setButtonTintList(android.content.res.ColorStateList.valueOf(0xFFFF6A00)); row.addView(check);
            TextView label=text(item.label(),14,0xFFF5F5F5); row.addView(label,new LinearLayout.LayoutParams(0,dp(44),1));
            Button remove=button("Delete"); row.addView(remove); remove.setOnClickListener(v->new AlertDialog.Builder(this).setTitle("Delete download?").setMessage(item.label()+" will be removed from this device.").setNegativeButton("Cancel",null).setPositiveButton("Delete",(d,w)->{ if(DownloadStorage.delete(item)){Toast.makeText(this,"Download deleted",Toast.LENGTH_SHORT).show();render();}else Toast.makeText(this,"Could not delete download",Toast.LENGTH_SHORT).show(); }).show());
            LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2); lp.bottomMargin=dp(7); list.addView(row,lp); rows.add(new Row(item,check));
        }
    }
    private void confirmDeleteSelected(){ List<DownloadStorage.DownloadItem> selected=new ArrayList<>(); for(Row r:rows) if(r.check.isChecked()) selected.add(r.item); if(selected.isEmpty()){Toast.makeText(this,"Select at least one download",Toast.LENGTH_SHORT).show();return;}
        new AlertDialog.Builder(this).setTitle("Delete selected downloads?").setMessage("Delete "+selected.size()+" selected item(s) from this device?").setNegativeButton("Cancel",null).setPositiveButton("Delete",(d,w)->{int deleted=0;for(DownloadStorage.DownloadItem item:selected)if(DownloadStorage.delete(item))deleted++;Toast.makeText(this,"Deleted "+deleted+" item(s)",Toast.LENGTH_SHORT).show();render();}).show(); }
    private TextView text(String s,int size,int color){TextView t=new TextView(this);t.setText(s);t.setTextSize(size);t.setTextColor(color);return t;}
    private Button button(String s){Button b=new Button(this);b.setText(s);b.setTextSize(11);b.setAllCaps(false);b.setTextColor(0xFFF5F5F5);return b;}
    private int dp(int n){return (int)(n*getResources().getDisplayMetrics().density+.5f);}
    private static class Row{final DownloadStorage.DownloadItem item;final CheckBox check;Row(DownloadStorage.DownloadItem i,CheckBox c){item=i;check=c;}}
}
