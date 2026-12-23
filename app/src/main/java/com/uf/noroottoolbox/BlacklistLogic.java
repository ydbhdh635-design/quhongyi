package com.uf.noroottoolbox;

import java.util.LinkedHashSet;
import java.util.Set;

/** icon_blacklist 设置值的解析/拼装纯逻辑，可单元测试。 */
public final class BlacklistLogic {

    private BlacklistLogic() {
    }

    /** 解析 settings get 的返回值；null/空/"null" 视为空集合。 */
    public static Set<String> parse(String raw) {
        Set<String> result = new LinkedHashSet<>();
        if (raw == null) return result;
        String trimmed = raw.trim();
        if (trimmed.isEmpty() || "null".equals(trimmed)) return result;
        for (String part : trimmed.split(",")) {
            String slot = part.trim();
            if (!slot.isEmpty()) result.add(slot);
        }
        return result;
    }

    /** 拼装 settings put 的值；空集合返回空串（调用方应改用 settings delete）。 */
    public static String join(Set<String> slots) {
        return String.join(",", slots);
    }

    /** 返回增删一个槽位后的新集合，不改原集合，保留未知槽位。 */
    public static Set<String> toggled(Set<String> current, String slot, boolean hide) {
        Set<String> next = new LinkedHashSet<>(current);
        if (hide) next.add(slot);
        else next.remove(slot);
        return next;
    }
}
