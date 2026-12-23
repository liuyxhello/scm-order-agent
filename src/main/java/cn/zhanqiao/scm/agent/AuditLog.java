package cn.zhanqiao.scm.agent;

import org.springframework.stereotype.Component;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;

/** 进程内审计日志（演示用）。生产应换成持久化 + 不可篡改存储。 */
@Component
public class AuditLog {
    private final Deque<String> entries = new ArrayDeque<>();
    private static final int MAX = 500;

    public synchronized void record(String caseId, String event, String detail) {
        entries.addLast(System.currentTimeMillis() + " | " + caseId + " | " + event + " | " + detail);
        while (entries.size() > MAX) entries.removeFirst();
    }

    public synchronized List<String> recent(int limit) {
        List<String> list = new ArrayList<>(entries);
        Collections.reverse(list);
        return list.stream().limit(Math.max(1, limit)).toList();
    }
}
