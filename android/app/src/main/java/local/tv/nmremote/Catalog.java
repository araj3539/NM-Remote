package local.tv.nmremote;

import org.json.JSONArray;
import org.json.JSONObject;
import java.net.URI;
import java.util.*;

final class Catalog {
    // Keep old indices stable so saved preferences never refer to an unrelated title.
    static final int MOV=5;
    static final String[] CODES = {"nf", "pv", "hs", "lg", "hianime", "mov"};
    static final String[] NAMES = {"Netflix", "Prime Video", "Disney+", "Lionsgate Play", "HiAnime", "NetMirror"};
    static final String[] PAGES = {"all", "movie", "show"};
    record Item(int provider, String id, String title, String art, String meta, String summary) {}
    record Row(String title, List<Item> items) {}
    record Page(List<Item> featured, List<Row> shelves) {}
    record Detail(Item item, List<Item> seasons, int selected, List<Item> episodes) {}
    record Video(String url, String referrer, String name) {}

    static String field(JSONObject obj, String... keys) {
        if (obj != null) for (String key : keys) {
            Object v = obj.opt(key);
            if (v instanceof String || v instanceof Number) {
                String text = v.toString().trim();
                if (!text.isEmpty()) return text;
            }
        }
        return "";
    }

    static String id(Object v) {
        if (v instanceof JSONObject obj) v = obj.opt("id");
        if (v instanceof Number num) {
            long n = num.longValue();
            if (n <= 0 || n >= 10000000000000000L || n != num.doubleValue()) return "";
            return Long.toString(n);
        }
        return v instanceof String s && s.trim().matches("[A-Za-z0-9_-]{1,47}") ? s.trim() : "";
    }

    static boolean secure(String url) {
        if (url == null || url.length() >= 4096 || !url.startsWith("https://")) return false;
        try {
            URI uri = URI.create(url);
            return uri.getHost() != null && uri.getUserInfo() == null && uri.getFragment() == null;
        } catch (IllegalArgumentException e) { return false; }
    }

    static String movArt(String url){
        if(!secure(url))return "";
        URI u=URI.create(url);
        String host=u.getHost().toLowerCase(Locale.ROOT);
        if(u.getPort()!=-1)return "";
        return host.equals("netmirror.mov")||host.equals("m.media-amazon.com")||
            host.equals("image.tmdb.org")||host.matches("p[a-z]+[.]aoneroom[.]com")?url:"";
    }

    static String image(String pattern, String id) {
        if (id(id).isEmpty() || pattern.isEmpty()) return "";
        String u = pattern.replace("------------------", id);
        if (!secure(u)) return "";
        URI uri = URI.create(u);
        String host = uri.getHost();
        if (uri.getPort() != -1) return "";
        return host.equals("imgcdn.kim") ||
            (host.endsWith(".nflxso.net") && uri.normalize().getPath().startsWith("/dnm/api/")) ? u : "";
    }

    static Item info(JSONObject obj, int provider, String id, String art) {
        List<String> parts = new ArrayList<>();
        for (String key : new String[]{"year","runtime","ua","hdsd"}) {
            String s = field(obj, key);
            if (!s.isEmpty()) parts.add(s);
        }
        return new Item(provider, id, field(obj,"title","name","t","ep","s"), art,
            String.join("  ·  ", parts), field(obj,"description","desc"));
    }

    static List<Item> items(Object data, int provider, String pattern) {
        List<Item> result = new ArrayList<>();
        if (data instanceof String csv) data = new JSONArray(Arrays.asList(csv.split(",",81)));
        if (data instanceof JSONArray array) {
            for (int i=0; i<array.length() && result.size()<80; i++) {
                Object value = array.opt(i);
                String key = id(value);
                if (key.isEmpty()) continue;
                result.add(info(array.optJSONObject(i), provider, key, image(pattern,key)));
            }
        }
        return result;
    }

    static Page page(JSONObject json) {
        List<Item> features = new ArrayList<>();
        List<Row> rows = new ArrayList<>();
        String wide = field(json,"detailsimgcdn","imgcdn_h","imgcdn");
        JSONArray slider = json.optJSONArray("slider");
        for (int i=0; slider != null && i<slider.length() && features.size()<12; i++) {
            JSONObject obj = slider.optJSONObject(i);
            String key = id(obj);
            if (key.isEmpty()) continue;
            String art = image(field(obj,"img"),key);
            features.add(info(obj,0,key,art.isEmpty()? image(wide,key):art));
        }
        JSONArray posts = json.optJSONArray("post");
        for (int i=0; posts != null && i<posts.length() && rows.size()<64; i++) {
            JSONObject row = posts.optJSONObject(i);
            if (row == null) continue;
            List<Item> cards = items(row.opt("ids"),0,field(json,"imgcdn_h","imgcdn"));
            if (!cards.isEmpty()) rows.add(new Row(field(row,"cate"),cards));
        }
        if (features.isEmpty() && !rows.isEmpty()) {
            Item first = rows.get(0).items().get(0);
            features.add(new Item(0, first.id(),first.title(),image(wide,first.id()),first.meta(),first.summary()));
        }
        return new Page(features,rows);
    }

    static Detail detail(JSONObject json, Item original) {
        String art = image(field(json,"main_poster"),original.id());
        Item item = info(json,original.provider(),original.id(),art.isEmpty()?original.art():art);
        JSONArray a = json.optJSONArray("season");
        List<Item> seasons = items(a,original.provider(),"");
        int selected = 0;
        for (int i=0; a != null && i<a.length(); i++) {
            JSONObject obj = a.optJSONObject(i);
            if (obj == null || !obj.optBoolean("selected")) continue;
            for (int j=0;j<seasons.size();j++) if (seasons.get(j).id().equals(id(obj))) selected = j;
        }
        return new Detail(item,seasons,selected,items(json.opt("episodes"),original.provider(),""));
    }

    static List<Item> search(JSONObject json, int provider) {
        String source = field(json,"ott");
        if (!source.isEmpty() && !CODES[provider].equals(source)) throw new IllegalArgumentException();
        List<Item> list = items(json.opt("searchResult"),provider,field(json,"imgcdn","imgcdn_h"));
        return list.isEmpty()?items(json.opt("results"),provider,field(json,"imgcdn","imgcdn_h")):list;
    }

    static List<Item> merge(List<List<Item>> feeds, int provider, String query) {
        List<Item> result = new ArrayList<>();
        for (int pass=0;pass<2;pass++) for (int i=0;i<80;i++) {
            for (List<Item> feed:feeds) {
                if (i>=feed.size()) continue;
                Item card = feed.get(i);
                if ((provider<0 || card.provider()==provider) &&
                    card.title().equalsIgnoreCase(query)==(pass==0)) result.add(card);
            }
        }
        return result;
    }

    static Video video(JSONObject json, Item item) {
        String url = field(json,"video_link"), ref = field(json,"referer"), title = field(json,"title");
        if (!secure(url)) throw new IllegalArgumentException();
        return new Video(url,secure(ref)?ref:"", title.isEmpty()?item.title():title);
    }
}
