package com.xiaozhi.utils;

import net.sourceforge.pinyin4j.PinyinHelper;

/**
 * 汉字转拼音工具：MultiNet 自定义唤醒词的命令必须是拼音（如 ni hao da da）。
 */
public final class PinyinUtils {

    private PinyinUtils() {
    }

    /**
     * 转成小写、空格分隔、无声调的拼音；非汉字字符原样保留。
     */
    public static String toPinyin(String text) {
        if (text == null || text.isEmpty()) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (char c : text.toCharArray()) {
            if (c >= 0x4E00 && c <= 0x9FFF) {
                String[] arr = PinyinHelper.toHanyuPinyinStringArray(c);
                String py = (arr != null && arr.length > 0) ? arr[0] : String.valueOf(c);
                sb.append(py.replaceAll("[0-9]", "")).append(' ');
            } else if (!Character.isWhitespace(c)) {
                sb.append(c).append(' ');
            }
        }
        return sb.toString().trim().toLowerCase();
    }
}
