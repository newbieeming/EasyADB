package me.newbieeming.uiagent;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.UiAutomation;
import android.graphics.Rect;
import android.os.Build;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.accessibility.AccessibilityWindowInfo;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * 通过 app_process 运行的轻量 UI 层级代理。
 * UiAutomation 与 UiAutomationConnection 属于隐藏接口，使用反射建立连接；
 * 调用方将 DEX 临时上传到 /data/local/tmp，进程结束后清理。
 */
@SuppressWarnings("deprecation")
public final class UiHierarchyAgent {
    private static final int MAX_DEPTH = 128;
    private static final int WINDOW_READY_TIMEOUT_MS = 400;

    private UiHierarchyAgent() {
    }

    public static void main(String[] args) {
        UiAutomation uiAutomation = null;
        HandlerThread handlerThread = null;
        try {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return;
            allowHiddenApis();
            handlerThread = new HandlerThread("EasyAdbUiAgent");
            handlerThread.start();
            uiAutomation = createUiAutomation(handlerThread.getLooper());
            connect(uiAutomation);
            configureServiceInfo(uiAutomation);
            String xml = captureHierarchy(uiAutomation);
            System.out.write(xml.getBytes(StandardCharsets.UTF_8));
            System.out.flush();
        } catch (Throwable error) {
            error.printStackTrace(System.err);
        } finally {
            disconnect(uiAutomation);
            try {
                if (handlerThread != null) {
                    handlerThread.quitSafely();
                }
            } finally {
                System.exit(0);
            }
        }
    }

    private static void allowHiddenApis() {
        // 新版 Android 限制隐藏接口访问，尽力申请反射豁免；失败由宿主回退处理。
        try {
            Class<?> vmRuntimeClass = Class.forName("dalvik.system.VMRuntime");
            Object vmRuntime = vmRuntimeClass.getDeclaredMethod("getRuntime").invoke(null);
            Method setExemptions = vmRuntimeClass.getDeclaredMethod(
                "setHiddenApiExemptions",
                String[].class
            );
            setExemptions.invoke(
                vmRuntime,
                (Object) new String[]{
                    "Landroid/app/UiAutomation",
                    "Landroid/app/UiAutomationConnection",
                    "Landroid/app/IUiAutomationConnection"
                }
            );
        } catch (Throwable ignored) {
        }
    }

    private static UiAutomation createUiAutomation(Looper looper) throws Exception {
        Class<?> connectionClass = Class.forName("android.app.UiAutomationConnection");
        Constructor<?> connectionConstructor = connectionClass.getDeclaredConstructor();
        connectionConstructor.setAccessible(true);
        Object connection = connectionConstructor.newInstance();

        Class<?> connectionInterface = Class.forName("android.app.IUiAutomationConnection");
        Constructor<UiAutomation> automationConstructor =
            UiAutomation.class.getDeclaredConstructor(Looper.class, connectionInterface);
        automationConstructor.setAccessible(true);
        return automationConstructor.newInstance(looper, connection);
    }

    private static void connect(UiAutomation uiAutomation) throws Exception {
        // 无参 connect 会暂停其他无障碍服务，缺少带标志的接口时交由桌面端读取 View 层级。
        Method connect = UiAutomation.class.getDeclaredMethod("connect", int.class);
        connect.setAccessible(true);
        connect.invoke(uiAutomation, UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES);
    }

    private static void configureServiceInfo(UiAutomation uiAutomation) {
        // 交互窗口与资源 ID 是多窗口捕获所需能力，采集过程不调用 waitForIdle。
        AccessibilityServiceInfo info = uiAutomation.getServiceInfo();
        if (info == null) {
            info = new AccessibilityServiceInfo();
        }
        info.flags |= AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
            | AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS;
        uiAutomation.setServiceInfo(info);
    }

    private static String captureHierarchy(UiAutomation uiAutomation) {
        List<WindowCapture> captures = collectWindows(uiAutomation);
        if (captures.isEmpty()) {
            AccessibilityNodeInfo root = uiAutomation.getRootInActiveWindow();
            if (root != null) {
                Rect bounds = new Rect();
                root.getBoundsInScreen(bounds);
                if (hasArea(bounds)) {
                    captures.add(new WindowCapture(
                        "-1",
                        "",
                        "application",
                        0,
                        true,
                        true,
                        bounds,
                        root
                    ));
                }
            }
        }
        // 按 layer 升序输出，上层弹窗和悬浮窗口会排在背景窗口之后并保留更高的层级。
        Collections.sort(captures, new Comparator<WindowCapture>() {
            @Override
            public int compare(WindowCapture left, WindowCapture right) {
                return Integer.compare(left.layer, right.layer);
            }
        });

        StringBuilder xml = new StringBuilder(16384);
        xml.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        xml.append("<hierarchy source=\"ui-agent\" rotation=\"0\">\n");
        for (WindowCapture capture : captures) {
            appendWindow(xml, capture);
        }
        xml.append("</hierarchy>\n");
        return xml.toString();
    }

    private static List<WindowCapture> collectWindows(UiAutomation uiAutomation) {
        // 轮询等待期间只读取窗口元数据并按排序后的 ID 判稳，避免反复跨进程拉取根节点树。
        long deadline = SystemClock.uptimeMillis() + WINDOW_READY_TIMEOUT_MS;
        List<Integer> previousIds = Collections.emptyList();
        while (true) {
            List<AccessibilityWindowInfo> windows = uiAutomation.getWindows();
            List<Integer> ids = new ArrayList<>();
            boolean hasActiveWindow = false;
            if (windows != null) {
                for (AccessibilityWindowInfo window : windows) {
                    if (window == null) {
                        continue;
                    }
                    Rect bounds = new Rect();
                    window.getBoundsInScreen(bounds);
                    if (!hasArea(bounds)) {
                        continue;
                    }
                    ids.add(window.getId());
                    hasActiveWindow |= window.isActive() || window.isFocused();
                }
            }
            Collections.sort(ids);
            if (SystemClock.uptimeMillis() >= deadline || (hasActiveWindow && ids.equals(previousIds))) {
                return readWindows(uiAutomation);
            }
            previousIds = ids;
            SystemClock.sleep(40);
        }
    }

    private static List<WindowCapture> readWindows(UiAutomation uiAutomation) {
        List<WindowCapture> captures = new ArrayList<>();
        List<AccessibilityWindowInfo> windows = uiAutomation.getWindows();
        if (windows == null) {
            return captures;
        }
        for (AccessibilityWindowInfo window : windows) {
            if (window == null) {
                continue;
            }
            Rect bounds = new Rect();
            window.getBoundsInScreen(bounds);
            AccessibilityNodeInfo root = window.getRoot();
            if (!hasArea(bounds) || root == null) {
                continue;
            }
            captures.add(new WindowCapture(
                String.valueOf(window.getId()),
                stringValue(window.getTitle()),
                windowTypeName(window.getType()),
                window.getLayer(),
                window.isActive(),
                window.isFocused(),
                bounds,
                root
            ));
        }
        return captures;
    }

    private static void appendWindow(StringBuilder xml, WindowCapture capture) {
        xml.append("  <window id=\"").append(escapeAttribute(capture.id))
            .append("\" title=\"").append(escapeAttribute(capture.title))
            .append("\" type=\"").append(escapeAttribute(capture.type))
            .append("\" layer=\"").append(capture.layer)
            .append("\" active=\"").append(capture.active)
            .append("\" focused=\"").append(capture.focused)
            .append("\" bounds=\"").append(escapeAttribute(formatBounds(capture.bounds)))
            .append("\">\n");
        appendNode(xml, capture.root, 0, 0, 2);
        xml.append("  </window>\n");
    }

    private static void appendNode(
        StringBuilder xml,
        AccessibilityNodeInfo node,
        int index,
        int depth,
        int indent
    ) {
        // 深度上限用于限制异常 OEM 无障碍树的递归层数。
        if (node == null || depth > MAX_DEPTH) {
            return;
        }
        Rect bounds = new Rect();
        node.getBoundsInScreen(bounds);
        appendIndent(xml, indent);
        xml.append("<node index=\"").append(index)
            .append("\" text=\"").append(escapeAttribute(stringValue(node.getText())))
            .append("\" resource-id=\"").append(escapeAttribute(stringValue(node.getViewIdResourceName())))
            .append("\" class=\"").append(escapeAttribute(stringValue(node.getClassName())))
            .append("\" package=\"").append(escapeAttribute(stringValue(node.getPackageName())))
            .append("\" content-desc=\"").append(escapeAttribute(stringValue(node.getContentDescription())))
            .append("\" checkable=\"").append(node.isCheckable())
            .append("\" checked=\"").append(node.isChecked())
            .append("\" clickable=\"").append(node.isClickable())
            .append("\" enabled=\"").append(node.isEnabled())
            .append("\" focusable=\"").append(node.isFocusable())
            .append("\" focused=\"").append(node.isFocused())
            .append("\" scrollable=\"").append(node.isScrollable())
            .append("\" long-clickable=\"").append(node.isLongClickable())
            .append("\" password=\"").append(node.isPassword())
            .append("\" selected=\"").append(node.isSelected())
            .append("\" bounds=\"").append(escapeAttribute(formatBounds(bounds)))
            .append("\">\n");

        int childCount = node.getChildCount();
        for (int childIndex = 0; childIndex < childCount; childIndex++) {
            AccessibilityNodeInfo child = node.getChild(childIndex);
            if (child != null) {
                appendNode(xml, child, childIndex, depth + 1, indent + 2);
            }
        }
        appendIndent(xml, indent);
        xml.append("</node>\n");
    }

    private static void appendIndent(StringBuilder xml, int count) {
        for (int index = 0; index < count; index++) {
            xml.append(' ');
        }
    }

    private static String windowTypeName(int type) {
        switch (type) {
            case AccessibilityWindowInfo.TYPE_APPLICATION:
                return "application";
            case AccessibilityWindowInfo.TYPE_SYSTEM:
                return "system";
            case AccessibilityWindowInfo.TYPE_INPUT_METHOD:
                return "input_method";
            case AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY:
            case AccessibilityWindowInfo.TYPE_MAGNIFICATION_OVERLAY:
                return "accessibility_overlay";
            case AccessibilityWindowInfo.TYPE_SPLIT_SCREEN_DIVIDER:
                return "split_screen_divider";
            default:
                return "unknown";
        }
    }

    private static boolean hasArea(Rect bounds) {
        return bounds.left < bounds.right && bounds.top < bounds.bottom;
    }

    private static String formatBounds(Rect bounds) {
        return "[" + bounds.left + "," + bounds.top + "]["
            + bounds.right + "," + bounds.bottom + "]";
    }

    private static String stringValue(CharSequence value) {
        return value == null ? "" : value.toString();
    }

    private static String escapeAttribute(String value) {
        StringBuilder escaped = new StringBuilder(value.length() + 16);
        for (int index = 0; index < value.length(); index++) {
            char character = value.charAt(index);
            if (character < 0x20
                && character != '\t'
                && character != '\n'
                && character != '\r') {
                continue;
            }
            if (Character.isHighSurrogate(character)) {
                if (index + 1 < value.length() && Character.isLowSurrogate(value.charAt(index + 1))) {
                    escaped.append(character).append(value.charAt(++index));
                }
                continue;
            }
            if (Character.isLowSurrogate(character) || character == 0xFFFE || character == 0xFFFF) {
                continue;
            }
            switch (character) {
                case '&':
                    escaped.append("&amp;");
                    break;
                case '<':
                    escaped.append("&lt;");
                    break;
                case '>':
                    escaped.append("&gt;");
                    break;
                case '"':
                    escaped.append("&quot;");
                    break;
                case '\'':
                    escaped.append("&apos;");
                    break;
                case '\t':
                    escaped.append("&#9;");
                    break;
                case '\n':
                    escaped.append("&#10;");
                    break;
                case '\r':
                    escaped.append("&#13;");
                    break;
                default:
                    escaped.append(character);
                    break;
            }
        }
        return escaped.toString();
    }

    private static void disconnect(UiAutomation uiAutomation) {
        if (uiAutomation == null) {
            return;
        }
        try {
            Method disconnect = UiAutomation.class.getDeclaredMethod("disconnect");
            disconnect.setAccessible(true);
            disconnect.invoke(uiAutomation);
        } catch (Throwable ignored) {
        }
    }

    private static final class WindowCapture {
        final String id;
        final String title;
        final String type;
        final int layer;
        final boolean active;
        final boolean focused;
        final Rect bounds;
        final AccessibilityNodeInfo root;

        WindowCapture(
            String id,
            String title,
            String type,
            int layer,
            boolean active,
            boolean focused,
            Rect bounds,
            AccessibilityNodeInfo root
        ) {
            this.id = id;
            this.title = title;
            this.type = type;
            this.layer = layer;
            this.active = active;
            this.focused = focused;
            this.bounds = bounds;
            this.root = root;
        }
    }
}
