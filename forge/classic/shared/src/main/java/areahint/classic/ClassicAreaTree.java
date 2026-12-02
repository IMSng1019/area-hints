package areahint.classic;

import com.google.gson.JsonObject;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** 编辑器使用域名真实名称连接父子节点，搜索同时匹配真实名称和联合域名。 */
public final class ClassicAreaTree {
    public static final class Row {
        public final String name, display, parent;
        public final int depth;
        public final boolean branch;
        Row(JsonObject area,int depth,boolean branch) {
            name = ClassicArea.string(area,"name");
            String surface = ClassicArea.string(area,"surfacename");
            display = surface == null || name.equals(surface) ? name : name + " (" + surface + ")";
            parent = ClassicArea.string(area,"base-name");
            this.depth = depth;
            this.branch = branch;
        }
        public int indent(int width) { return Math.min(depth*9,Math.max(0,width/3)); }
    }

    private final List<Row> order = new ArrayList<>();
    private final Map<String,Row> rowsByName = new HashMap<>();
    private final Set<String> collapsed = new HashSet<>();
    private String cachedQuery;
    private List<Row> cachedRows;

    void load(List<JsonObject> records) {
        cachedQuery = null;
        order.clear();
        rowsByName.clear();
        List<JsonObject> sorted = new ArrayList<>(records);
        sorted.sort(Comparator.comparingInt((JsonObject area) -> area.get("level").getAsInt())
                .thenComparing(area -> ClassicArea.string(area,"name")));
        Map<String,List<JsonObject>> children = new HashMap<>();
        Set<String> names = new HashSet<>();
        for (JsonObject area : sorted) {
            names.add(ClassicArea.string(area,"name"));
            children.computeIfAbsent(ClassicArea.string(area,"base-name"),k -> new ArrayList<>()).add(area);
        }
        collapsed.retainAll(names);
        for (JsonObject area : sorted)
            if (!names.contains(ClassicArea.string(area,"base-name"))) append(area,children);
        // 旧存档可能有孤立的引用环，每个真实域名只展示一次。
        for (JsonObject area : sorted) if (!rowsByName.containsKey(ClassicArea.string(area,"name"))) append(area,children);
    }

    private void append(JsonObject root,Map<String,List<JsonObject>> children) {
        Deque<Row> pending = new ArrayDeque<>();
        pending.push(new Row(root,0,children.containsKey(ClassicArea.string(root,"name"))));
        while (!pending.isEmpty()) {
            Row row = pending.pop();
            if (rowsByName.putIfAbsent(row.name,row)!=null) continue;
            order.add(row);
            List<JsonObject> branch = children.get(row.name);
            if (branch==null) continue;
            for (int i=branch.size()-1;i>=0;i--) {
                JsonObject child=branch.get(i);
                pending.push(new Row(child,row.depth+1,children.containsKey(ClassicArea.string(child,"name"))));
            }
        }
    }

    public boolean folded(String name) { return collapsed.contains(name); }
    public void toggle(String name) {
        if (!collapsed.remove(name)) collapsed.add(name);
        cachedQuery=null;
    }
    public List<Row> rows(String text) {
        String query=text.toLowerCase(Locale.ROOT).trim();
        if (query.equals(cachedQuery)) return cachedRows;
        List<Row> result=new ArrayList<>();
        int hiddenAfter=Integer.MAX_VALUE;
        for (Row row : order) {
            if (!query.isEmpty()) {
                if (row.display.toLowerCase(Locale.ROOT).contains(query)) result.add(row);
            } else if (row.depth<=hiddenAfter) {
                result.add(row);
                hiddenAfter=folded(row.name) ? row.depth : Integer.MAX_VALUE;
            }
        }
        cachedRows=Collections.unmodifiableList(result);
        cachedQuery=query;
        return cachedRows;
    }

    // 打开选择器时展开所选节点的全部祖先，并滚动到它所在的行。
    public int reveal(String name) {
        Row selected=rowsByName.get(name);
        Set<String> visited=new HashSet<>();
        for (Row row=selected; row!=null && visited.add(row.name);row=rowsByName.get(row.parent)) {
            if (collapsed.remove(row.parent)) cachedQuery=null;
        }
        return selected==null ? 0 : Math.max(0,rows("").indexOf(selected));
    }
}
