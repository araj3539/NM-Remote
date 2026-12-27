package local.tv.nmremote;

import android.app.*;
import android.os.*;
import android.content.*;
import android.text.*;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.widget.*;
import androidx.core.view.WindowCompat;
import androidx.recyclerview.widget.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;
import static local.tv.nmremote.Catalog.*;
import static local.tv.nmremote.Ui.*;

public class MainActivity extends Activity {
    private final ExecutorService pool=Executors.newFixedThreadPool(6);
    private final Handler handler=new Handler(Looper.getMainLooper());
    private final Map<Integer,Page> pages=new HashMap<>();
    private Ui u;
    private Service api;
    private FrameLayout root,content,overlay;
    private int section=-1, epoch, attempt, seasonRequest;
    private List<Integer> providers=Arrays.asList(0,1,2);
    private AlertDialog pending;
    private boolean inFront;
    private Video waiting;
    private AppUpdates updates;
    private TextView updateButton;

    Service anonymous(){ return new Service(); }
    UpdateFeed updateFeed(){ return new UpdateFeed(); }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        WindowCompat.setDecorFitsSystemWindows(getWindow(),false);
        u=new Ui(this);
        root=new FrameLayout(this);
        root.setBackgroundColor(BG);
        u.insets(root,false);
        setContentView(root);
        if (Build.VERSION.SDK_INT>=33) getOnBackInvokedDispatcher().registerOnBackInvokedCallback(0,this::goBack);
        api=anonymous();
        updates=new AppUpdates(this,updateFeed(),available->{
            if(updateButton!=null)updateButton.setVisibility(available?View.VISIBLE:View.GONE);
        });
        tab(0);
        load(api::providers,p->providers=p,error->{});
    }

    private <T> void load(Callable<T> task,Consumer<T> success,Consumer<String> fail) {
        int key=epoch;
        pool.execute(()->{
            try {
                T result=task.call();
                handler.post(()->{ if(key==epoch) success.accept(result); });
            } catch(Exception e) {
                handler.post(()->{
                    if(key!=epoch)return;
                    fail.accept(e instanceof Service.Notice ? e.getMessage() :
                        e instanceof IllegalArgumentException ? "This title has no compatible video." :
                        "Couldn’t reach the service. Check your connection and try again.");
                });
            }
        });
    }

    private void clear() {
        epoch++; attempt++; seasonRequest++;
        waiting=null;
        if(pending!=null){ pending.dismiss(); pending=null; }
        handler.removeCallbacksAndMessages(null);
        root.removeAllViews();
        overlay=null;
    }

    private EditText entry(String hint,int length) {
        EditText e=new EditText(this);
        e.setSingleLine();e.setTextSize(16);e.setTextColor(WHITE);e.setHintTextColor(DIM);
        e.setHint(hint);e.setTypeface(u.body);e.setBackground(u.round(PLATE,14));u.pad(e,16,10);
        e.setFilters(new InputFilter[]{new InputFilter.LengthFilter(length)});
        return e;
    }

    private void tab(int index) {
        u.keyboard(root,false);
        clear();section=index;
        LinearLayout screen=u.stack(false);
        root.addView(screen,M,M);
        LinearLayout bar=u.stack(true); u.pad(bar,16,0);
        bar.addView(u.icon(R.drawable.ic_brand,PINK),u.d(29),u.d(29));
        u.space(bar,8);
        u.flex(bar,u.label(index==0?"NM Remote":new String[]{"","Movies","Series","Search"}[index],22,WHITE,true));
        updateButton=u.button("Update",0,true,updates::offer);
        updateButton.setMinHeight(u.d(44));
        updateButton.setVisibility(updates.available()?View.VISIBLE:View.GONE);
        bar.addView(updateButton,W,W);
        bar.addView(u.control(R.drawable.ic_more,"Options",this::options),u.d(48),u.d(48));
        screen.addView(bar,M,u.d(60));
        content=new FrameLayout(this); u.flex(screen,content);
        LinearLayout nav=u.stack(true);
        nav.setBackgroundColor(0xff101420);
        String[] titles={"Home","Movies","Series","Search"};
        int[] icons={R.drawable.ic_home,R.drawable.ic_movie,R.drawable.ic_series,R.drawable.ic_search};
        for(int i=0;i<4;i++) {
            int n=i,color=i==index?PINK:DIM;
            LinearLayout link=u.stack(false);
            link.setGravity(Gravity.CENTER); u.pad(link,0,8);
            link.addView(u.icon(icons[i],color),u.d(23),u.d(23));
            u.space(link,4); link.addView(u.label(titles[i],12,color,true),W,W);
            link.setContentDescription("Browse "+titles[i]);
            link.setSelected(i==index);
            u.click(link,()->{if(section!=n) tab(n);});
            u.flex(nav,link);
        }
        screen.addView(nav,M,W);
        if(index==3)search();
        else if(pages.containsKey(index))browse(pages.get(index));
        else {
            spin(content);
            Service s=api;
            load(()->s.home(index),p->{pages.put(index,p);browse(p);},error->failure(content,error,()->tab(index)));
        }
    }

    private void options() {
        new AlertDialog.Builder(this).setTitle("NM Remote")
            .setItems(new String[]{"Refresh","Check for updates","About NM Remote"},(dialog,i)->{
                if(i==0){pages.remove(section);tab(section);}
                if(i==1)updates.check(true);
                if(i==2)new AlertDialog.Builder(this).setTitle("NM Remote for Android")
                    .setMessage("Version "+BuildConfig.VERSION_NAME+"\n\nIndependent client based on araj3539/NM-Remote. Only play content you are authorized to access.\n\nBrowsing opens without a login. NetMirror receives searches and playback requests. Playback sessions stay in memory. GitHub hosts update checks and downloads.")
                    .setPositiveButton("Close",null).show();
            }).show();
    }

    private void spin(FrameLayout parent) {
        parent.removeAllViews();
        u.layer(parent,new ProgressBar(this),u.d(36),u.d(36),Gravity.CENTER);
    }
    private void failure(FrameLayout parent,String error,Runnable retry) {
        parent.removeAllViews();
        LinearLayout box=u.stack(false);u.pad(box,28,18);box.setGravity(Gravity.CENTER);
        TextView t=u.label(error,16,DIM,false); t.setGravity(Gravity.CENTER);box.addView(t);
        u.space(box,16);box.addView(u.button("Try again",0,true,retry));
        u.layer(parent,box,M,W,Gravity.CENTER);
    }
    private RecyclerView list(boolean horizontal) {
        RecyclerView rv=new RecyclerView(this);
        rv.setLayoutManager(new LinearLayoutManager(this,horizontal?RecyclerView.HORIZONTAL:RecyclerView.VERTICAL,false));
        rv.setItemAnimator(null);
        rv.setClipToPadding(false);
        rv.setOverScrollMode(View.OVER_SCROLL_NEVER);
        return rv;
    }
    private static final class Holder extends RecyclerView.ViewHolder { Holder(View view){super(view);} }
    private void browse(Page page) {
        content.removeAllViews();
        RecyclerView feed=list(false);
        content.addView(feed,M,M);
        FrameLayout hero=new FrameLayout(this);
        hero.setLayoutParams(new RecyclerView.LayoutParams(M,W));
        feature(hero,page.featured(),0);
        feed.setAdapter(new RecyclerView.Adapter<Holder>() {
            public int getItemCount(){return 1+page.shelves().size();}
            public int getItemViewType(int n){return n==0?0:1;}
            public Holder onCreateViewHolder(ViewGroup p,int type) {
                if(type==0)return new Holder(hero);
                LinearLayout row=u.stack(false);
                row.setLayoutParams(new RecyclerView.LayoutParams(M,W));
                TextView title=u.label("",19,WHITE,true);u.pad(title,18,12);row.addView(title);
                RecyclerView cards=list(true);u.pad(cards,13,0);row.addView(cards,M,W);
                u.space(row,9);
                return new Holder(row);
            }
            public void onBindViewHolder(Holder holder,int n) {
                if(n==0)return;
                Row row=page.shelves().get(n-1);
                LinearLayout l=(LinearLayout)holder.itemView;
                ((TextView)l.getChildAt(0)).setText(row.title().isEmpty()?"Explore":row.title());
                RecyclerView cards=(RecyclerView)l.getChildAt(1);
                cards.setAdapter(new Cards(row.items(),false));cards.scrollToPosition(0);
            }
        });
    }

    private void feature(FrameLayout hero,List<Item> features,int pos) {
        Item item=features.get(pos);
        hero.removeAllViews();
        hero.setTag(item);
        int height=u.d(Math.min(418,Math.max(330,u.width)));
        ImageView art=u.cover(0);
        u.art(art,item.art(),true);hero.addView(art,M,height);
        hero.addView(u.fade(),M,M);
        LinearLayout box=u.stack(false); u.pad(box,18,12);
        TextView tag=u.label("FEATURED",11,PINK,true);tag.setLetterSpacing(.17f);box.addView(tag);
        u.space(box,5);
        TextView title=u.label(item.title().isEmpty()?"Featured title":item.title(),29,WHITE,true);
        title.setMaxLines(2);box.addView(title);
        TextView meta=u.label(item.meta(),13,WHITE,false);meta.setMaxLines(1);box.addView(meta);
        TextView description=u.label(item.summary(),14,DIM,false);description.setMaxLines(2);
        description.setVisibility(item.summary().isEmpty()?View.GONE:View.VISIBLE);
        box.addView(description);
        if(item.title().isEmpty()||item.meta().isEmpty()){
            Service s=api;
            load(()->s.details(item),detail->{
                if(hero.getTag()!=item)return;
                Item info=detail.item();
                if(!info.title().isEmpty())title.setText(info.title());
                meta.setText(info.meta());
                if(!info.summary().isEmpty()){description.setText(info.summary());description.setVisibility(View.VISIBLE);}
                if(item.art().isEmpty())u.art(art,info.art(),true);
            },error->{});
        }
        u.space(box,15);
        LinearLayout actions=u.stack(true);
        u.flex(actions,u.button("Play",R.drawable.ic_play,true,()->play(item))); u.space(actions,12);
        u.flex(actions,u.button("Details",R.drawable.ic_info,false,()->details(item)));
        box.addView(actions,M,W);
        u.layer(hero,box,M,W,Gravity.BOTTOM);
        if(features.size()>1) {
            LinearLayout pager=u.stack(true);
            pager.setBackground(u.round(0x99090c15,23));
            pager.addView(u.control(R.drawable.ic_prev,"Previous feature",()->feature(hero,features,(pos+features.size()-1)%features.size())),u.d(48),u.d(48));
            pager.addView(u.label((pos+1)+" / "+features.size(),12,WHITE,true));
            pager.addView(u.control(R.drawable.ic_next,"Next feature",()->feature(hero,features,(pos+1)%features.size())),u.d(48),u.d(48));
            FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(W,W,Gravity.END|Gravity.TOP);
            lp.setMargins(0,u.d(12),u.d(15),0);hero.addView(pager,lp);
        }
    }

    private final class Cards extends RecyclerView.Adapter<Holder> {
        final List<Item> cards;
        final boolean grid;
        Cards(List<Item> cards,boolean grid){this.cards=cards;this.grid=grid;}
        public int getItemCount(){return cards.size();}
        public Holder onCreateViewHolder(ViewGroup p,int type) {
            LinearLayout tile=u.stack(false);
            int width=grid?(u.width-26)/2:Math.min(240,Math.round(u.width*.52f));
            tile.setLayoutParams(new RecyclerView.LayoutParams(grid?M:u.d(width),W));
            u.pad(tile,5,4);
            tile.addView(u.cover(12),M,u.d((width-10)*(grid?1.35f:.565f)));
            TextView title=u.label("",14,WHITE,true);title.setMaxLines(2);u.pad(title,1,5);tile.addView(title);
            if(grid)tile.addView(u.label("",12,DIM,false));
            return new Holder(tile);
        }
        public void onBindViewHolder(Holder h,int n) {
            Item item=cards.get(n);
            LinearLayout tile=(LinearLayout)h.itemView;
            ImageView poster=(ImageView)tile.getChildAt(0);
            u.art(poster,item.art(),false);
            if(item.art().isEmpty()){
                int[] tones={0x00314684,0x855443ce,0x88678fa6,0x805d2562,0x737b5839,0x804498aa};
                poster.setColorFilter(tones[Math.floorMod(item.id().hashCode(),tones.length)],android.graphics.PorterDuff.Mode.SRC_ATOP);
            } else poster.clearColorFilter();
            TextView caption=(TextView)tile.getChildAt(1);
            caption.setText(item.title().isEmpty()?"View details":item.title());
            caption.setVisibility(item.title().isEmpty()&&!item.art().isEmpty()&&!grid?View.GONE:View.VISIBLE);
            tile.setContentDescription(item.title().isEmpty()?"Open title "+(n+1):item.title()+" on "+NAMES[item.provider()]);
            if(grid)((TextView)tile.getChildAt(2)).setText(NAMES[item.provider()]);
            u.click(tile,()->details(item));
        }
    }

    private void search() {
        LinearLayout screen=u.stack(false);
        content.addView(screen,M,M);
        LinearLayout entry=u.stack(true);u.pad(entry,16,4);
        EditText q=entry("Search movies and series",80);
        q.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        q.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        u.flex(entry,q);
        entry.addView(u.control(R.drawable.ic_close,"Clear search",()->{q.setText("");u.keyboard(q,true);}),u.d(48),u.d(48));
        screen.addView(entry,M,W);
        LinearLayout filters=u.stack(true);u.pad(filters,12,5);
        HorizontalScrollView scroll=new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);scroll.addView(filters,W,W);screen.addView(scroll,M,W);
        TextView status=u.label("Search across your available services.",14,DIM,false);
        u.pad(status,18,9);screen.addView(status,M,W);
        RecyclerView grid=list(false);grid.setLayoutManager(new GridLayoutManager(this,2));
        u.pad(grid,13,6);u.flex(screen,grid);
        class Search implements TextWatcher {
            final List<List<Item>> feeds=new ArrayList<>();
            int filter=-1,remaining,failed,seq;
            String query="";
            Runnable delayed;
            void chips() {
                filters.removeAllViews();
                List<Integer> choices=new ArrayList<>(providers);choices.add(0,-1);
                for(int p:choices) {
                    TextView chip=u.button(p<0?"All":NAMES[p],0,p==filter,()->{filter=p;chips();show();});
                    chip.setTextSize(13);chip.setMinHeight(u.d(44));
                    filters.addView(chip);u.space(filters,7);
                }
            }
            void show() {
                List<Item> result=merge(feeds,filter,query);
                grid.setAdapter(new Cards(result,true));
                grid.scrollToPosition(0);
                status.setText(query.isEmpty()?"Search across your available services.":
                    remaining>0?"Searching…":failed>0?"Some services didn’t respond. Tap to retry.":
                    result.isEmpty()?"No matches. Try another title.":result.size()+(result.size()==1?" result":" results"));
            }
            void run(boolean now) {
                if(delayed!=null)handler.removeCallbacks(delayed);
                int request=++seq;
                query=q.getText().toString().trim();
                String term=query;
                feeds.clear();failed=0;
                for(int i=0;i<CODES.length;i++)feeds.add(Collections.emptyList());
                List<Integer> sources=providers;
                remaining=term.isEmpty()?0:sources.size();
                chips();show();
                if(term.isEmpty())return;
                Service s=api;
                delayed=()->{
                    for(int p:sources)load(()->s.find(term,p),list->{
                        if(seq==request){feeds.set(p,list);remaining--;show();}
                    },error->{if(seq==request){failed++;remaining--;show();}});
                };
                handler.postDelayed(delayed,now?0:450);
            }
            public void beforeTextChanged(CharSequence s,int a,int b,int c){}
            public void onTextChanged(CharSequence s,int a,int b,int c){}
            public void afterTextChanged(Editable e){run(false);}
        }
        Search search=new Search();
        search.chips();
        q.addTextChangedListener(search);
        q.setOnEditorActionListener((v,id,event)->{u.keyboard(q,false);search.run(true);return true;});
        status.setOnClickListener(v->{if(search.failed>0)search.run(true);});
        u.keyboard(q,true);
    }

    private void details(Item item) {
        u.keyboard(root,false);
        if(overlay!=null)root.removeView(overlay);
        FrameLayout panel=new FrameLayout(this);
        overlay=panel;
        panel.setClickable(true);panel.setBackgroundColor(BG);root.addView(panel,M,M);
        FrameLayout body=new FrameLayout(this); panel.addView(body,M,M);
        ImageView close=u.control(R.drawable.ic_back,"Go back",this::goBack);
        close.setBackground(u.round(0xc8090c15,25));
        FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(u.d(48),u.d(48));
        lp.setMargins(u.d(12),u.d(12),0,0);
        panel.addView(close,lp);
        spin(body);
        Service s=api;
        load(()->s.details(item),detail->{
            if(overlay!=panel)return;
            body.removeAllViews();
            ScrollView scroll=new ScrollView(this);body.addView(scroll,M,M);
            LinearLayout box=u.stack(false);scroll.addView(box,M,W);
            FrameLayout hero=new FrameLayout(this);
            ImageView art=u.cover(0);
            Item info=detail.item();
            u.art(art,info.art(),true);hero.addView(art,M,M);hero.addView(u.fade(),M,M);
            box.addView(hero,M,u.d(Math.round(u.width*.69f)));
            LinearLayout more=u.stack(false); u.pad(more,20,14);box.addView(more,M,W);
            more.addView(u.label(NAMES[item.provider()],14,PINK,true));
            u.space(more,5);
            String title=info.title().isEmpty()?item.title():info.title();
            more.addView(u.label(title.isEmpty()?"Title details":title,28,WHITE,true));
            if(!info.meta().isEmpty()){u.space(more,8);more.addView(u.label(info.meta(),14,DIM,false));}
            u.space(more,18);
            boolean series=!detail.episodes().isEmpty()||!detail.seasons().isEmpty();
            if(!series)more.addView(u.button("Play",R.drawable.ic_play,true,()->play(info)),M,W);
            if(!info.summary().isEmpty()){
                u.space(more,16); TextView summary=u.label(info.summary(),15,DIM,false);
                summary.setLineSpacing(u.d(4),1); more.addView(summary);
            }
            if(!series)return;
            u.space(more,18);
            more.addView(u.label("Episodes",21,WHITE,true));
            HorizontalScrollView strip=new HorizontalScrollView(this);strip.setHorizontalScrollBarEnabled(false);
            LinearLayout chips=u.stack(true);u.pad(chips,0,12);strip.addView(chips,W,W);more.addView(strip,M,W);
            LinearLayout episodes=u.stack(false);more.addView(episodes,M,W);
            class Seasons {
                void select(int index,List<Item> data) {
                    int request=++seasonRequest;
                    chips.removeAllViews();episodes.removeAllViews();
                    for(int i=0;i<detail.seasons().size();i++){
                        int pos=i;
                        String name=detail.seasons().get(i).title();
                        if(name.isEmpty()||name.matches("[0-9]+"))name="Season "+(name.isEmpty()?i+1:name);
                        chips.addView(u.button(name,0,i==index,()->select(pos,Collections.emptyList())));
                        u.space(chips,8);
                    }
                    if(!data.isEmpty()){render(data);return;}
                    episodes.addView(new ProgressBar(MainActivity.this),u.d(40),u.d(40));
                    Item season=detail.seasons().get(index);
                    load(()->s.episodes(season),list->{
                        if(request!=seasonRequest)return;
                        if(list.isEmpty())error(index,"No episodes available.");else render(list);
                    },message->{if(request==seasonRequest)error(index,message);});
                }
                void error(int index,String message){
                    episodes.removeAllViews();
                    episodes.addView(u.label(message,14,DIM,false));
                    episodes.addView(u.button("Retry",0,false,()->select(index,Collections.emptyList())),M,W);
                }
                void render(List<Item> data){
                    episodes.removeAllViews();
                    int n=0;
                    for(Item ep:data){
                        n++;
                        String name=ep.title().isEmpty()?"Episode "+n:n+"   "+ep.title();
                        TextView row=u.button(name,R.drawable.ic_play,false,()->play(ep));
                        row.setGravity(Gravity.START|Gravity.CENTER_VERTICAL);row.setCompoundDrawablePadding(u.d(14));
                        episodes.addView(row,M,W); u.space(episodes,8);
                    }
                }
            }
            new Seasons().select(detail.selected(),detail.episodes());
        },error->{if(overlay==panel)failure(body,error,()->details(item));});
    }

    private void play(Item item) {
        if(pending!=null)return;
        int request=++attempt;
        AlertDialog dialog=new AlertDialog.Builder(this).setMessage("Opening video…")
            .setNegativeButton("Cancel",(d,i)->d.cancel()).create();
        pending=dialog;
        dialog.setOnCancelListener(d->{attempt++;pending=null;});
        dialog.show();
        Service s=api;
        load(()->s.video(item),video->{
            if(attempt!=request)return;
            dialog.dismiss();pending=null;
            if(inFront)open(video);else waiting=video;
        },error->{
            if(attempt!=request)return;
            dialog.dismiss();pending=null;
            new AlertDialog.Builder(this).setTitle("Playback unavailable").setMessage(error)
              .setNegativeButton("Close",null).setPositiveButton("Retry",(d,i)->play(item)).show();
        });
    }

    @androidx.annotation.OptIn(markerClass=androidx.media3.common.util.UnstableApi.class)
    private void open(Video v) {
        WatchActivity.next=v;
        startActivity(new Intent(this,WatchActivity.class));
    }
    private void goBack() {
        if(overlay!=null){seasonRequest++;root.removeView(overlay);overlay=null;}
        else if(section>0)tab(0);
        else finish();
    }
    @Override public void onBackPressed(){goBack();}
    @Override protected void onResume(){super.onResume();inFront=true;updates.resume();if(waiting!=null){open(waiting);waiting=null;}}
    @Override protected void onPause(){inFront=false;super.onPause();}
    @Override protected void onDestroy(){updates.close();clear();pool.shutdownNow();u.close();super.onDestroy();}
}
