package areahint.classic;

import java.util.ArrayList;
import java.util.List;

final class LegacyBooks {
    /** 每页保留完整 Unicode 码点，长行和已有换行均可翻页阅读。 */
    static List<String> pages(String text) {
        List<String> result = new ArrayList<>();
        int from = 0;
        while (from < text.length()) {
            int end = Math.min(from + 230,text.length());
            if (end < text.length() && Character.isHighSurrogate(text.charAt(end-1))) end--;
            if (end < text.length()) {
                int newline = text.lastIndexOf('\n',end-1);
                if (newline >= from) end = newline+1;
            }
            result.add(text.substring(from,end));
            from = end;
        }
        if (result.isEmpty()) result.add("");
        return result;
    }
}
