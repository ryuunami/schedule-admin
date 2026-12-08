package io.github.ryuunami.schedule.core.repository;

import java.net.InetAddress;
import java.net.NetworkInterface;
import java.security.SecureRandom;
import java.util.Enumeration;

/**
 * 线程安全的 64 位分布式雪花 ID 生成器，用于生成单调递增的日志主键。
 */
public class SnowflakeIdGenerator {

    private static final long EPOCH = 1735689600000L; // 2025-01-01T00:00:00Z
    private static final long NODE_ID_BITS = 10L;
    private static final long SEQUENCE_BITS = 12L;
    private static final long MAX_NODE_ID = (1L << NODE_ID_BITS) - 1;
    private static final long MAX_SEQUENCE = (1L << SEQUENCE_BITS) - 1;

    private final long nodeId;
    private long lastTimestamp = -1L;
    private long sequence = 0L;

    public SnowflakeIdGenerator() {
        this(deriveNodeId());
    }

    public SnowflakeIdGenerator(long nodeId) {
        if (nodeId < 0 || nodeId > MAX_NODE_ID) {
            throw new IllegalArgumentException("nodeId must be between 0 and " + MAX_NODE_ID);
        }
        this.nodeId = nodeId;
    }

    public synchronized long nextId() {
        long now = System.currentTimeMillis();
        if (now < lastTimestamp) {
            now = waitNextMillis(lastTimestamp);
        }
        if (now == lastTimestamp) {
            sequence = (sequence + 1) & MAX_SEQUENCE;
            if (sequence == 0) {
                now = waitNextMillis(lastTimestamp);
            }
        } else {
            sequence = 0L;
        }
        lastTimestamp = now;
        return ((now - EPOCH) << (NODE_ID_BITS + SEQUENCE_BITS))
                | (nodeId << SEQUENCE_BITS)
                | sequence;
    }

    private long waitNextMillis(long ts) {
        long now = System.currentTimeMillis();
        while (now <= ts) {
            Thread.onSpinWait();
            now = System.currentTimeMillis();
        }
        return now;
    }

    private static long deriveNodeId() {
        try {
            StringBuilder sb = new StringBuilder();
            Enumeration<NetworkInterface> interfaces = NetworkInterface.getNetworkInterfaces();
            while (interfaces != null && interfaces.hasMoreElements()) {
                NetworkInterface ni = interfaces.nextElement();
                byte[] mac = ni.getHardwareAddress();
                if (mac != null) {
                    for (byte b : mac) {
                        sb.append(String.format("%02X", b));
                    }
                }
            }
            sb.append(InetAddress.getLocalHost().getHostName());
            sb.append(ProcessHandle.current().pid());
            return Math.abs(sb.toString().hashCode()) & MAX_NODE_ID;
        } catch (Exception e) {
            return new SecureRandom().nextInt((int) MAX_NODE_ID + 1);
        }
    }
}
