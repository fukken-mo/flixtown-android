package com.flixtown.tv;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Phone-only surface: normal Android touch scrolling, never Leanback selection or focus scrolling. */
final class MobileCatalogPage {
    interface Open { void open(Catalog.Item item); }
    final LinearLayout root;
    private final Activity a;
    private final Open open,watch;
    private final LinearLayout header,controls;
    private final TextView heading,empty;
    private final EditText search;
    private final Button categoryBtn,sortBtn;
    private final RecyclerView grid,settings;
    private final GridLayoutManager manager;
    private final Posters posters;
    private final Map<String,State> states=new HashMap<>();
    private List<Catalog.Item> source=new ArrayList<>();
    private List<Catalog.Category> categories=new ArrayList<>();
    private String tab="";
    private State state=new State();
    private boolean updatingFields;
    private int pendingRestore=-1;
    private static final String[] SORTS={"Recently added","Title A–Z","Top rated","Release year"};
    private final Runnable queryChanged=()->{state.query=searchText();apply(true);};
    private static final class State {String category="",query="";int sort,position,offset;boolean saved;}
    MobileCatalogPage(Activity a,Open open,Open watch){
        this.a=a;this.open=open;this.watch=watch;
        root=new LinearLayout(a);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(Ui.BG);
        root.setFocusableInTouchMode(true);
        header=new LinearLayout(a);header.setOrientation(LinearLayout.VERTICAL);header.setPadding(dp(16),dp(12),dp(16),dp(8));
        root.addView(header,new LinearLayout.LayoutParams(-1,-2));
        heading=Ui.heading(a,"Movies",26);heading.setTextColor(Ui.TEXT);header.addView(heading,new LinearLayout.LayoutParams(-1,-2));
        search=new EditText(a);search.setSingleLine(true);search.setTextSize(15);search.setTextColor(Ui.TEXT);search.setHintTextColor(Ui.TEXT_2);
        search.setHint("Search movies");search.setContentDescription("Search titles");search.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        search.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        search.setPadding(dp(14),0,dp(14),0);search.setBackground(Ui.rounded(0xFF202026,12,a));
        LinearLayout.LayoutParams sp=new LinearLayout.LayoutParams(-1,dp(48));sp.topMargin=dp(10);header.addView(search,sp);
        search.setOnEditorActionListener((v,id,e)->{hideKeyboard();search.clearFocus();return true;});
        search.addTextChangedListener(new TextWatcher(){
            public void beforeTextChanged(CharSequence s,int start,int count,int after){}
            public void onTextChanged(CharSequence s,int start,int before,int count){if(!updatingFields){search.removeCallbacks(queryChanged);search.postDelayed(queryChanged,180);}}
            public void afterTextChanged(Editable e){}
        });
        controls=new LinearLayout(a);controls.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams cp=new LinearLayout.LayoutParams(-1,dp(46));cp.topMargin=dp(4);header.addView(controls,cp);
        categoryBtn=button("All categories");sortBtn=button(SORTS[0]);controls.addView(categoryBtn,new LinearLayout.LayoutParams(0,-1,1));
        LinearLayout.LayoutParams sortP=new LinearLayout.LayoutParams(0,-1,1);sortP.leftMargin=dp(8);controls.addView(sortBtn,sortP);
        categoryBtn.setOnClickListener(v->pickCategory());sortBtn.setOnClickListener(v->new AlertDialog.Builder(a).setTitle("Sort by")
            .setSingleChoiceItems(SORTS,state.sort,(dialog,i)->{dialog.dismiss();state.sort=i;labels();apply(true);}).setNegativeButton("Cancel",null).show());
        FrameLayout body=new FrameLayout(a);root.addView(body,new LinearLayout.LayoutParams(-1,0,1));
        grid=new RecyclerView(a);grid.setId(View.generateViewId());grid.setContentDescription("Title grid");grid.setClipToPadding(false);
        grid.setPadding(dp(8),dp(4),dp(8),dp(18));grid.setItemAnimator(null);
        grid.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        manager=new GridLayoutManager(a,2);grid.setLayoutManager(manager);posters=new Posters();grid.setAdapter(posters);
        body.addView(grid,new FrameLayout.LayoutParams(-1,-1));
        settings=new RecyclerView(a);settings.setContentDescription("Settings list");settings.setLayoutManager(new LinearLayoutManager(a));
        settings.setPadding(dp(8),0,dp(8),dp(16));settings.setClipToPadding(false);settings.setItemAnimator(null);
        settings.setDescendantFocusability(ViewGroup.FOCUS_BLOCK_DESCENDANTS);
        settings.setVisibility(View.GONE);body.addView(settings,new FrameLayout.LayoutParams(-1,-1));
        empty=Ui.text(a,"Loading titles…",15);empty.setTextColor(Ui.TEXT_2);empty.setGravity(Gravity.CENTER);empty.setPadding(dp(24),0,dp(24),0);
        body.addView(empty,new FrameLayout.LayoutParams(-1,-1));empty.setVisibility(View.GONE);
    }
    private int dp(int value){return Ui.dp(a,value);}
    private Button button(String text){Button b=new Button(a);b.setAllCaps(false);b.setTextSize(12);b.setTextColor(Ui.TEXT);
        b.setText(text);b.setSingleLine(true);b.setEllipsize(TextUtils.TruncateAt.END);b.setMinWidth(0);b.setMinimumWidth(0);b.setPadding(dp(8),0,dp(8),0);
        b.setStateListAnimator(null);b.setBackground(Ui.rounded(0xFF202026,10,a));b.setFocusable(false);return b;}
    private String searchText(){return search.getText().toString();}
    private void hideKeyboard(){InputMethodManager ime=(InputMethodManager)a.getSystemService(Context.INPUT_METHOD_SERVICE);
        if(ime!=null)ime.hideSoftInputFromWindow(search.getWindowToken(),0);}
    private void remember(){
        if(tab.isEmpty()||tab.equals("Settings"))return;
        search.removeCallbacks(queryChanged);state.query=searchText();int p=manager.findFirstVisibleItemPosition();
        if(p>=0){state.position=p;View v=manager.findViewByPosition(p);state.offset=v==null?0:v.getTop()-grid.getPaddingTop();}
    }
    void showCatalog(String target,List<Catalog.Item> items,List<Catalog.Category> cats){
        boolean switched=!target.equals(tab);
        if(switched){remember();hideKeyboard();search.clearFocus();tab=target;state=states.computeIfAbsent(tab,k->new State());
            heading.setText(tab.equals("Series")?"TV Shows":"Movies");search.setHint(tab.equals("Series")?"Search TV shows":"Search movies");
            updatingFields=true;search.setText(state.query);updatingFields=false;}
        source=new ArrayList<>(items);categories=new ArrayList<>(cats);
        search.setVisibility(View.VISIBLE);controls.setVisibility(View.VISIBLE);grid.setVisibility(View.VISIBLE);settings.setVisibility(View.GONE);
        labels();apply(false);if(switched && posters.getItemCount()>0)manager.scrollToPositionWithOffset(Math.min(state.position,posters.getItemCount()-1),state.offset);
    }
    boolean showSettings(SettingsPage adapter){
        if(tab.equals("Settings"))return false;
        remember();hideKeyboard();search.clearFocus();tab="Settings";heading.setText("Settings");
        search.setVisibility(View.GONE);controls.setVisibility(View.GONE);grid.setVisibility(View.GONE);empty.setVisibility(View.GONE);
        if(settings.getAdapter()!=adapter)settings.setAdapter(adapter);settings.setVisibility(View.VISIBLE);return true;
    }
    int firstPosition(){return tab.equals("Settings")?0:Math.max(0,manager.findFirstVisibleItemPosition());}
    void restore(int p){if(posters.getItemCount()==0){pendingRestore=p;return;}manager.scrollToPositionWithOffset(Math.min(p,posters.getItemCount()-1),0);}
    boolean clearSearch(){if(tab.equals("Settings")||searchText().isEmpty())return false;search.setText("");hideKeyboard();search.clearFocus();return true;}
    private void labels(){String label="All categories";
        if(state.category.equals("@saved"))label="My List";else if(state.category.equals("@continue"))label="Continue Watching";
        else for(Catalog.Category c:categories)if(c.id.equals(state.category))label=c.name;
        categoryBtn.setText(label+" ▾");sortBtn.setText(SORTS[state.sort]+" ▾");}
    private void pickCategory(){
        final List<String> names=new ArrayList<>(),ids=new ArrayList<>();names.add("All categories");ids.add("");
        names.add("My List");ids.add("@saved");names.add("Continue Watching");ids.add("@continue");
        for(Catalog.Category c:categories){names.add(c.name);ids.add(c.id);}
        new AlertDialog.Builder(a).setTitle("Category").setSingleChoiceItems(names.toArray(new String[0]),Math.max(0,ids.indexOf(state.category)),
            (dialog,i)->{dialog.dismiss();state.category=ids.get(i);labels();apply(true);}).setNegativeButton("Cancel",null).show();
    }
    private void apply(boolean reset){
        if(tab.equals("Settings"))return;
        String query=state.query.trim().toLowerCase(Locale.ROOT);
        String favorites=Api.prefs(a).getString("favorites","");
        List<Catalog.Item> next=new ArrayList<>();HashSet<String> seen=new HashSet<>();
        for(Catalog.Item item:source){
            if(!query.isEmpty()&&!item.title.toLowerCase(Locale.ROOT).contains(query))continue;
            String cat=state.category;
            if(cat.equals("@saved")){if(!favorites.contains("|"+item.key()+"|"))continue;}
            else if(cat.equals("@continue")){Catalog.Progress p=Catalog.progress(a,item);if(p.position<15000&&!p.upNext)continue;}
            else if(!cat.isEmpty()&&!cat.equals(item.categoryId))continue;
            if(seen.add(item.key()))next.add(item);
        }
        if(state.sort==0)next.sort((x,y)->Integer.compare(y.added,x.added));
        else if(state.sort==1)next.sort((x,y)->x.title.compareToIgnoreCase(y.title));
        else if(state.sort==2)next.sort((x,y)->Double.compare(Ratings.value(y),Ratings.value(x)));
        else next.sort((x,y)->Integer.compare(y.year,x.year));
        int pos=manager.findFirstVisibleItemPosition();View anchor=manager.findViewByPosition(pos);
        int offset=anchor==null?0:anchor.getTop()-grid.getPaddingTop();
        String key=pos>=0&&pos<posters.items.size()?posters.items.get(pos).key():null;
        if(!posters.same(next)){
            posters.items=next;posters.notifyDataSetChanged();
            if(!reset&&key!=null){int target=-1;for(int i=0;i<next.size();i++)if(next.get(i).key().equals(key)){target=i;break;}
                if(target>=0)manager.scrollToPositionWithOffset(target,offset);}
        }
        if(reset&&!next.isEmpty())manager.scrollToPositionWithOffset(0,0);
        if(pendingRestore>=0&&!next.isEmpty()){int p=pendingRestore;pendingRestore=-1;restore(p);}
        empty.setText(source.isEmpty()?"Your titles will appear here when loaded.":"No matching titles");
        empty.setVisibility(next.isEmpty()?View.VISIBLE:View.GONE);
    }
    void refreshText(){if(!tab.equals("Settings")&&posters.getItemCount()>0)posters.notifyItemRangeChanged(0,posters.getItemCount(),"ratings");}
    private final class Posters extends RecyclerView.Adapter<Card>{
        List<Catalog.Item> items=new ArrayList<>();
        Posters(){setHasStableIds(true);}
        public int getItemCount(){return items.size();}
        public long getItemId(int position){Catalog.Item i=items.get(position);try{long id=Long.parseLong(i.id);return i.kind.equals("series")?-1-id:id;}catch(Exception e){return i.key().hashCode();}}
        boolean same(List<Catalog.Item> next){if(next.size()!=items.size())return false;
            for(int i=0;i<next.size();i++){Catalog.Item x=next.get(i),y=items.get(i);if(!x.key().equals(y.key())||!x.title.equals(y.title)||!x.poster.equals(y.poster)||x.year!=y.year)return false;}return true;}
        public Card onCreateViewHolder(ViewGroup parent,int type){
            LinearLayout cell=new LinearLayout(a);cell.setOrientation(LinearLayout.VERTICAL);cell.setPadding(dp(5),dp(4),dp(5),dp(12));cell.setClickable(true);cell.setFocusable(false);
            cell.setLayoutParams(new RecyclerView.LayoutParams(-1,-2));
            FrameLayout artwork=new FrameLayout(a){
                @Override protected void onMeasure(int w,int h){int width=View.MeasureSpec.getSize(w);super.onMeasure(w,View.MeasureSpec.makeMeasureSpec(width*3/2,View.MeasureSpec.EXACTLY));}
            };
            GradientDrawable bg=Ui.rounded(0xFF202026,10,a);artwork.setBackground(bg);artwork.setClipToOutline(true);
            cell.addView(artwork,new LinearLayout.LayoutParams(-1,-2));
            TextView fallback=Ui.text(a,"",14);fallback.setGravity(Gravity.CENTER);fallback.setPadding(dp(8),0,dp(8),0);fallback.setMaxLines(4);artwork.addView(fallback,new FrameLayout.LayoutParams(-1,-1));
            ImageView img=new ImageView(a);img.setScaleType(ImageView.ScaleType.CENTER_CROP);artwork.addView(img,new FrameLayout.LayoutParams(-1,-1));
            TextView title=Ui.text(a,"",14);title.setTypeface(null,Typeface.BOLD);title.setTextColor(Ui.TEXT);title.setMaxLines(2);title.setMinLines(2);title.setEllipsize(TextUtils.TruncateAt.END);
            title.setPadding(0,dp(5),0,0);cell.addView(title,new LinearLayout.LayoutParams(-1,-2));
            TextView meta=Ui.text(a,"",12);meta.setTextColor(Ui.TEXT_2);meta.setSingleLine(true);cell.addView(meta,new LinearLayout.LayoutParams(-1,-2));
            Card c=new Card(cell,img,fallback,title,meta);
            cell.setOnClickListener(v->{int p=c.getBindingAdapterPosition();if(p==RecyclerView.NO_POSITION)return;Catalog.Item i=items.get(p);if(state.category.equals("@continue"))watch.open(i);else open.open(i);});
            return c;
        }
        public void onBindViewHolder(Card c,int p){Catalog.Item i=items.get(p);c.title.setText(i.title);c.fallback.setText(i.title);c.itemView.setContentDescription(i.title);
            c.meta.setText(meta(i));Images.load(c.image,i.poster,Math.max(dp(100),a.getResources().getDisplayMetrics().widthPixels/2));Ratings.want(i);}
        @Override public void onBindViewHolder(Card c,int p,List<Object> payloads){if(payloads.contains("ratings"))c.meta.setText(meta(items.get(p)));else onBindViewHolder(c,p);}
        String meta(Catalog.Item i){String year=i.year>1900?String.valueOf(i.year):"";String rating=Ratings.label(i);return year.isEmpty()?rating:rating.isEmpty()?year:year+" · "+rating;}
    }
    private static final class Card extends RecyclerView.ViewHolder{
        final ImageView image;final TextView fallback,title,meta;
        Card(View v,ImageView image,TextView fallback,TextView title,TextView meta){super(v);this.image=image;this.fallback=fallback;this.title=title;this.meta=meta;}
    }
}
