package ai.portal.heymuse.dashboardtest;

import android.app.Activity;
import android.app.Instrumentation;
import android.graphics.drawable.AnimatedImageDrawable;
import android.os.Bundle;
import android.graphics.Typeface;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;
import java.lang.reflect.Constructor;
import java.util.concurrent.atomic.AtomicReference;
import android.content.Context;
import org.json.JSONArray;
import org.json.JSONObject;
import java.lang.reflect.Method;
import java.time.ZonedDateTime;

/** Standalone test package using the actual release DEX and its own private storage. */
public final class DashboardTest extends Instrumentation {
    private Object cards;
    private Method current,run;
    private JSONArray list() throws Exception { return new JSONArray((String) current.invoke(cards)); }
    private void send(String name, String params, boolean success) throws Exception {
        JSONObject result = (JSONObject) run.invoke(cards, "display."+name, new JSONObject(params));
        if (result.getBoolean("ok") != success) throw new AssertionError(name + " " + result);
    }
    private void check(boolean ok) { if (!ok) throw new AssertionError(); }
    private double contrast(int text, int background) {
        double a = android.graphics.Color.luminance(text);
        double b = android.graphics.Color.luminance(background);
        return (Math.max(a,b) + .05) / (Math.min(a,b) + .05);
    }
    private TextView find(View view, String text) {
        if (view instanceof TextView && text.contentEquals(((TextView)view).getText())) return (TextView)view;
        if (view instanceof ViewGroup) {
            ViewGroup group = (ViewGroup)view;
            for (int i = 0; i < group.getChildCount(); i++) {
                TextView match = find(group.getChildAt(i), text);
                if (match != null) return match;
            }
        }
        return null;
    }

    private View tile(View root, String topic) {
        return (View)find(root, topic).getParent().getParent();
    }

    private JSONArray orderedAt(long now) throws Exception {
        return new JSONArray((String)cards.getClass().getMethod("orderedAt", long.class).invoke(cards, now));
    }

    private void checkPriorities(Context context) throws Exception {
        Class<?> type = cards.getClass();
        java.util.Map<?,?> specs = (java.util.Map<?,?>)type.getMethod("specs").invoke(cards);
        for (String name : new String[]{"card","weather","calendar","emails","reminders","todos","graphic","image"}) {
            JSONObject fields = ((JSONObject)specs.get("display.show_" + name)).getJSONObject("optional");
            check(fields.has("priority") && fields.has("priority_seconds"));
        }
        check(specs.containsKey("display.set_priority"));
        check((boolean)type.getMethod("clear").invoke(cards));
        send("show_todos", "{topic:'Errands',items:[{text:'Bread',done:true}],priority:'low'}",true);
        send("show_card", "{topic:'Train',body:'Platform 3',priority:'HIGH'}",true);
        send("show_card", "{topic:'Notes',body:'One'}",true);
        send("show_card", "{topic:'Updates',body:'Two'}",true);
        send("set_priority", "{topic:' errands ',priority:'urgent',priority_seconds:900}",true);
        long until = list().getJSONObject(3).getLong("priority_until");
        JSONArray sorted = orderedAt(until - 1);
        check(sorted.getJSONObject(0).getString("topic").equals("Errands"));
        check(sorted.getJSONObject(1).getString("topic").equals("Train"));
        check(sorted.getJSONObject(2).getString("topic").equals("Updates"));
        check(sorted.getJSONObject(3).getString("topic").equals("Notes"));
        check(orderedAt(until).getJSONObject(3).getString("topic").equals("Errands"));
        send("show_todos", "{topic:'Errands',items:['Bread','Butter']}",true);
        cards = type.getConstructor(Context.class).newInstance(context);
        JSONObject updated = orderedAt(until - 1).getJSONObject(0);
        check(updated.getLong("priority_until") == until);
        check(updated.getJSONArray("items").getJSONObject(0).getBoolean("done"));
        check(orderedAt(until).getJSONObject(3).getString("topic").equals("Errands"));
        send("set_priority", "{topic:'Errands',priority:'normal'}",true);
        check(orderedAt(System.currentTimeMillis()).getJSONObject(0).getString("topic").equals("Train"));
        send("set_priority", "{topic:'Train',priority:'low'}",true);
        check(orderedAt(System.currentTimeMillis()).getJSONObject(3).getString("body").equals("Platform 3"));
        String before = list().toString();
        send("set_priority", "{topic:'Missing',priority:'urgent'}",false);
        send("set_priority", "{topic:'Train',priority:'top'}",false);
        send("set_priority", "{topic:'Train',priority:'high',priority_seconds:1.5}",false);
        send("show_card", "{topic:'Train',body:'bad',priority_seconds:30}",false);
        send("show_card", "{topic:'Train',body:'bad',priority:'high',priority_seconds:0}",false);
        check(before.equals(list().toString()));
        check((boolean)type.getMethod("clear").invoke(cards));
        send("show_card", "{topic:'Alert',body:'Act now',priority:'urgent'}",true);
        for (int i=0;i<12;i++) send("show_card", "{topic:'Item"+i+"',body:'News'}",true);
        check(list().length()==12 && orderedAt(System.currentTimeMillis()).getJSONObject(0).getString("topic").equals("Alert"));
        check(list().getJSONObject(10).getString("topic").equals("Item1"));
        send("show_card", "{topic:'Extra',body:'News',priority:'low'}",false);
        send("clear_card","{}",true);
        check(list().getJSONObject(0).getString("topic").equals("Item10"));
    }

    private void checkPreviews(View root, Method refresh, int w, int h) throws Exception {
        View mail = tile(root, "New emails");
        int height = mail.getHeight();
        check(find(mail, "Lunch moved to noon.") != null);
        TextView more = find(mail, "Show more");
        check(more.getParent() == mail && more.getBottom() == height - mail.getPaddingBottom());
        check(Math.abs(more.getLeft() + more.getRight() - mail.getWidth()) <= 1);
        check(more.performClick());
        root.measure(w,h);
        root.layout(0,0,800,1280);
        check(mail.getHeight() > height);
        check(find(tile(root, "Weather"), "Show more").getVisibility() == View.VISIBLE);
        check(find(tile(root, "Reminders"), "Show more").getVisibility() == View.GONE);
        TextView less = find(mail, "Show less");
        check(less.getBottom() == mail.getHeight() - mail.getPaddingBottom());
        android.widget.ScrollView feed = (android.widget.ScrollView)((ViewGroup)root).getChildAt(0);
        feed.scrollTo(0, 700);
        check(less.performClick());
        check(feed.getScrollY() == feed.getChildAt(0).getPaddingTop() + mail.getTop()
                - feed.getVerticalFadingEdgeLength());
        feed.scrollTo(0,0);
        root.measure(w,h);
        root.layout(0,0,800,1280);
        check(mail.getHeight() == height);

        send("show_reminders", "{topic:'Tasks',title:'Weekend errands',items:['One','Two','Three']}",true);
        send("show_card", "{topic:'Notice',body:'First\\nSecond\\nThird\\nFourth'}",true);
        refresh.invoke(root);
        root.measure(w,h);
        root.layout(0,0,800,1280);
        View notice = tile(root, "Notice");
        TextView body = find(notice, "First\nSecond\nThird\nFourth");
        check(body.getMaxLines() == 3 && find(notice, "Show more").getVisibility() == View.VISIBLE);
        check(find(notice, "Show more").performClick());
        root.measure(w,h);
        root.layout(0,0,800,1280);
        check(body.getLineCount() == 4 && find(notice, "Show less").getVisibility() == View.VISIBLE);
        check(find(root,"Tasks") == null);
        View reminders = tile(root, "Weekend errands");
        View third = (View)find(reminders, "Three").getParent().getParent();
        check(third.getVisibility() == View.GONE);
        check(find(reminders, "Show more").performClick());
        check(third.getVisibility() == View.VISIBLE && third.performClick());
        reminders = tile(root, "Weekend errands");
        check(find(reminders, "Show less") != null && find(tile(root, "Notice"), "Show less") != null);
        send("set_priority", "{topic:'Tasks',priority:'urgent'}",true);
        refresh.invoke(root);
        reminders = tile(root, "Weekend errands");
        check(((ViewGroup)reminders.getParent()).indexOfChild(reminders) == 0);
        check(find(reminders,"Show less") != null && find(root,"urgent") == null);
        check(find(reminders, "Show less").performClick());
        check(((View)find(reminders, "Three").getParent().getParent()).getVisibility() == View.GONE);
        send("clear_card","{topic:'Notice'}",true);
        TextView dismiss = find(reminders, "×");
        check("Dismiss Weekend errands".contentEquals(dismiss.getContentDescription()));
        check(dismiss.performClick() && find(root,"Weekend errands") == null);
    }

    // Use real release views but never draw test messages on the user's Home screen.
    private void checkDashboard(Context ctx) throws Throwable {
        AtomicReference<Throwable> error = new AtomicReference<>();
        runOnMainSync(() -> {
            try {
                Class<?> dashboard = Class.forName("ai.portal.heymuse.MuseDashboard");
                Constructor<?> make = dashboard.getDeclaredConstructor(Context.class, Typeface.class,
                        View.class, Runnable.class);
                make.setAccessible(true);
                Runnable noCall = () -> { throw new AssertionError("Unexpected call"); };
                View root = (View)make.newInstance(ctx, Typeface.DEFAULT, new View(ctx), noCall);
                Method refresh = dashboard.getDeclaredMethod("refresh");
                refresh.setAccessible(true);
                Method close = dashboard.getDeclaredMethod("close");
                close.setAccessible(true);
                try {
                    send("show_bubble","{text:'Read this'}",true);
                    refresh.invoke(root);
                    check(find(root,"Check in by 5pm.") != null);
                    check(find(root,"Private raw text") == null);
                    check(find(root,"Tomorrow") != null);
                    check(find(root,"Pick up parcel").getTextSize() >= 26);
                    int w = View.MeasureSpec.makeMeasureSpec(800, View.MeasureSpec.EXACTLY);
                    int h = View.MeasureSpec.makeMeasureSpec(1280, View.MeasureSpec.EXACTLY);
                    root.measure(w, h);
                    root.layout(0,0,800,1280);
                    ViewGroup scene = (ViewGroup)root;
                    android.widget.ScrollView feed = (android.widget.ScrollView)scene.getChildAt(0);
                    View avatar = scene.getChildAt(1);
                    TextView greeting = (TextView)scene.getChildAt(2);
                    float density = ctx.getResources().getDisplayMetrics().density;
                    check(greeting.getY() >= 176 * density);
                    check(avatar.getY() > greeting.getY() + greeting.getHeight());
                    // getHitRect ignores transforms on an unattached test view.
                    android.graphics.RectF bounds = new android.graphics.RectF(0, 0, avatar.getWidth(), avatar.getHeight());
                    avatar.getMatrix().mapRect(bounds);
                    int stackTop = feed.getTop() + feed.getChildAt(0).getPaddingTop();
                    check(stackTop - bounds.bottom >= 90);
                    feed.scrollTo(0,600);
                    bounds.set(0, 0, avatar.getWidth(), avatar.getHeight());
                    avatar.getMatrix().mapRect(bounds);
                    if (Math.abs(bounds.centerX()-400) > 1 || bounds.top <= 130 || bounds.width() < 140)
                        throw new AssertionError("Portrait "+bounds+" at "+feed.getScrollY());
                    check(feed.isVerticalFadingEdgeEnabled());
                    check(Math.abs(feed.getTop() - bounds.centerY()) <= 1);
                    int fadeEnd = feed.getTop() + feed.getVerticalFadingEdgeLength();
                    check(fadeEnd >= bounds.bottom + 70 * density && fadeEnd <= bounds.bottom + 90 * density);
                    ViewGroup stack = (ViewGroup)tile(root,"Reminders").getParent();
                    java.util.Set<Integer> shades = new java.util.HashSet<>();
                    for (int i=0;i<stack.getChildCount();i++) {
                        android.graphics.drawable.GradientDrawable surface =
                                (android.graphics.drawable.GradientDrawable)stack.getChildAt(i).getBackground();
                        int blue = surface.getColor().getDefaultColor();
                        check(android.graphics.Color.blue(blue) > android.graphics.Color.green(blue)
                                && android.graphics.Color.green(blue) > android.graphics.Color.red(blue));
                        check(contrast(0xff101d2b,blue) >= 8 && contrast(0xff102f51,blue) >= 7);
                        shades.add(blue);
                    }
                    check(shades.size() == 8 && shades.contains(0xffbad5f0));
                    for (String[] sample : new String[][]{{"Reminders","Pick up parcel"}, {"To-do","Buy apples"},
                            {"New emails","Check in by 5pm."}, {"Weather","Snow"}, {"Family","Walk"}}) {
                        String topic = sample[0];
                        android.graphics.drawable.GradientDrawable card =
                                (android.graphics.drawable.GradientDrawable)tile(root,topic).getBackground();
                        int background = card.getColor().getDefaultColor();
                        TextView title = find(root,topic);
                        TextView body = find(root,sample[1]);
                        int heading = title.getCurrentTextColor();
                        check(heading == 0xff102f51 && body.getCurrentTextColor() == 0xff101d2b);
                        check(title.getTypeface().getWeight() >= 600 && body.getTypeface().getWeight() == 400);
                        check(contrast(body.getCurrentTextColor(), background) >= 8);
                        check(contrast(heading, background) >= 7);
                    }
                    check(find(root,"Calendar") == null && find(root,"Family").isAccessibilityHeading());
                    check(find(root,"Run") == null && find(root,"Weekly distance").isAccessibilityHeading());
                    check(find(root,"Muse update") == null && find(root,"Travel").isAccessibilityHeading());
                    feed.scrollTo(0,0);
                    Method callState = dashboard.getDeclaredMethod("callState", Runnable.class);
                    callState.setAccessible(true);
                    int[] returns = {0};
                    callState.invoke(root, (Runnable)() -> returns[0]++);
                    refresh.invoke(root);
                    ViewGroup portrait = (ViewGroup)avatar;
                    View headset = portrait.getChildAt(portrait.getChildCount() - 1);
                    check(headset.getVisibility() == View.VISIBLE);
                    check(find(root,"Switch back to Muse").performClick());
                    check(avatar.performClick() && returns[0] == 2);
                    callState.invoke(root, (Object)null);
                    check(headset.getVisibility() == View.GONE);
                    TextView message = find(root,"Read this");
                    check(message != null && message.performClick());
                    check(!greeting.isClickable() && (greeting.getText().toString().startsWith("Good ")
                            || greeting.getText().toString().startsWith("Say ")));
                    root.measure(w,h);
                    root.layout(0,0,800,1280);
                    check(greeting.getY() >= 216 * density);
                    check(greeting.getTextSize() >= 29 * ctx.getResources().getDisplayMetrics().scaledDensity);
                    check(greeting.getLayout().getEllipsisCount(0) == 0);
                    check(find(root,"Check in by 5pm.") != null);
                    checkPreviews(root,refresh,w,h);
                } finally { close.invoke(root); }
            } catch (Throwable t) { error.set(t); }
        });
        if (error.get() != null) throw error.get();
    }

    private String bubbleText(long now, boolean dismissible) throws Exception {
        Object entry = cards.getClass().getMethod("bubbleAt",long.class).invoke(cards,now);
        check(dismissible == (boolean)entry.getClass().getMethod("getDismissible").invoke(entry));
        return (String)entry.getClass().getMethod("getText").invoke(entry);
    }

    private void checkReminderTime() throws Exception {
        Class<?> type = Class.forName("ai.portal.heymuse.ReminderTime");
        Method resolve = type.getMethod("resolve", String.class, ZonedDateTime.class);
        Method label = type.getMethod("label", String.class, ZonedDateTime.class);
        ZonedDateTime now = ZonedDateTime.parse("2026-12-21T20:10:00Z");
        String[][] checks = {
            {"Wed 5:08pm", "In 2 days"},
            {"Sunday evening", "In 6 days · evening"},
            {"19 Jan", "In 29 days"},
            {"2026-12-22", "Tomorrow"},
            {"2026-12-21T22:10:00+01:00", "In 1 hour"},
            {"in 30 minutes", "In 30 minutes"},
            {"2026-12-21T19:50:00Z", "20 minutes ago"}
        };
        for (String[] pair : checks) {
            String date = (String) resolve.invoke(null, pair[0], now);
            if (date == null || !pair[1].equals(label.invoke(null,date,now))) throw new AssertionError(pair[0]+" resolved to "+date);
        }
        String day = (String)resolve.invoke(null,"tomorrow",now);
        check("Today".equals(label.invoke(null,day,now.plusHours(4))));
        check("Yesterday".equals(label.invoke(null,day,now.plusDays(2))));
        check("Now".equals(label.invoke(null,resolve.invoke(null,"in 10 minutes",now),now.plusMinutes(10))));
        check(resolve.invoke(null,"2026-02-30",now)==null);
    }

    @Override public void onCreate(Bundle arguments) { super.onCreate(arguments); start(); }
    @Override public void onStart() {
        Bundle results = new Bundle();
        try {
            Context ctx = getTargetContext();
            check(ctx.getPackageName().equals("ai.portal.heymuse.dashboardtest"));
            ctx.getSharedPreferences("muse_display", 0).edit().clear()
                .putString("card","{\"title\":\"Reminder\",\"body\":\"one\"}").commit();
            Class<?> type = Class.forName("ai.portal.heymuse.HomeCards");
            cards = type.getConstructor(Context.class).newInstance(ctx);
            current = type.getMethod("current");
            run = type.getMethod("run", String.class, JSONObject.class);
            check(list().length() == 1);
            Method greetingAt = type.getMethod("greetingAt",long.class);
            for (int h = 0; h < 24; h++) {
                long stamp = ZonedDateTime.now().withHour(h).toInstant().toEpochMilli();
                String expected = h < 5 || h >= 18 ? "Good Evening" : h < 12 ? "Good Morning" : "Good Afternoon";
                check(expected.equals(greetingAt.invoke(cards, stamp)));
            }
            send("show_bubble", "{text:'Your train is on time'}",true);
            check("Your train is on time".equals(bubbleText(System.currentTimeMillis(),true)));
            send("show_bubble", "{text:' ',seconds:60}",false);
            send("show_bubble", "{text:'Hello',seconds:3}",false);
            send("clear_bubble","{}",true);
            bubbleText(System.currentTimeMillis(),false);
            send("show_bubble", "{text:'Hello',seconds:5}",true);
            ctx.getSharedPreferences("muse_display", 0).edit().putLong("bubble_until",1L).commit();
            bubbleText(System.currentTimeMillis(),false);
            check(list().length()==1);
            send("show_bubble","{slot:3,text:'Third'}",true);
            send("show_bubble","{slot:1,text:'First'}",true);
            send("show_bubble","{slot:5,text:'Overflow'}",false);
            send("clear_bubble","{slot:1.5}",false);
            long base = System.currentTimeMillis()+1500;
            check("First".equals(bubbleText(base, true)));
            check("Third".equals(bubbleText(base+8000, true)));
            check(bubbleText(base+16000, false).startsWith("Say "));
            check(bubbleText(base+24000, false).startsWith("Good "));
            check("First".equals(bubbleText(base+32000, true)));
            Method dismissBubble = type.getMethod("dismissBubble",String.class);
            send("show_bubble","{slot:1,text:'Replacement'}",true);
            check(!(boolean)dismissBubble.invoke(cards,"First"));
            check("Replacement".equals(bubbleText(System.currentTimeMillis(),true)));
            check((boolean)dismissBubble.invoke(cards,"Replacement"));
            check("Third".equals(bubbleText(System.currentTimeMillis(),true)));
            send("show_bubble","{slot:1,text:'Clear me'}",true);
            send("clear_bubble","{slot:1}",true);
            check("Third".equals(bubbleText(System.currentTimeMillis(),true)));
            send("show_bubble","{text:'Short',seconds:5}",true);
            check("Third".equals(bubbleText(base+5000, true)));
            send("clear_bubble","{}",true);
            for(int i=1;i<=5;i++) send("show_bubble","{text:'News"+i+"'}",true);
            for(int i=0;i<4;i++) check(("News"+(5-i)).equals(bubbleText(base+i*8000, true)));
            check(bubbleText(base+32000,false).startsWith("Say "));
            check(bubbleText(base+40000,false).startsWith("Good "));
            send("clear_bubble","{}",true);
            send("show_graphic", "{topic:'Weather',graphic:'rain'}",true);
            send("show_card", "{topic:'reminder',body:'two'}",true);
            check(list().length()==2 && list().getJSONObject(0).getString("body").equals("two"));
            send("show_graphic", "{topic:'Run',graphic:'progress',values:[101]}",false);
            send("show_graphic", "{topic:'Run',title:'Weekly distance',graphic:'bars',values:[10,30,20]}",true);
            send("show_image", "{topic:'Run',data:'invalid'}",false);
            check(list().getJSONObject(0).getString("graphic").equals("bars"));
            // Two-frame GIF, two colours, one pixel, no external network requests.
            String icon = "{topic:'Icon',data:'R0lGODlhAQABAIAAAAAAAP///yH5BAAKAAAALAAAAAABAAEAAAICRAEAIfkEAAoAAAAsAAAAAAEAAQAAAgJMAQA7'}";
            send("show_image",icon,true);
            String id = list().getJSONObject(0).getString("image");
            check(type.getMethod("loadImage",String.class).invoke(cards,id) instanceof AnimatedImageDrawable);
            send("clear_card", "{topic:'Icon'}",true);
            check(type.getMethod("loadImage",String.class).invoke(cards,id)==null);
            send("clear_card", "{topic:'Weather'}",true);
            check(list().length()==2);
            send("show_calendar", "{title:'Family',events:[{day:'Wed',time:'11:00',text:'Walk'}]}", true);
            send("show_calendar", "{events:[{day:'Wed'}]}", false);
            send("show_weather", "{temperature:'9°C',condition:'Snow',icon:'snow',forecast:[{day:'Fri',temperature:'8°C'}]}", true);
            checkReminderTime();
            send("show_reminders", "{items:[{text:'Pick up parcel',due:'tomorrow'}]}", true);
            send("show_reminders", "{items:[{text:'Unknown',due:'Before 5'}]}", false);
            send("show_todos", "{items:['Buy apples','Bread']}",true);
            Method toggle = type.getMethod("toggle",String.class,int.class,JSONObject.class);
            JSONObject first = list().getJSONObject(0).getJSONArray("items").getJSONObject(0);
            check((boolean)toggle.invoke(cards,"To-do",0,first));
            send("show_todos", "{items:['Bread','Buy apples']}",true);
            check(list().getJSONObject(0).getJSONArray("items").getJSONObject(1).getBoolean("done"));
            check(!(boolean)toggle.invoke(cards,"To-do",0,first));
            send("show_todos", "{items:[{text:'Buy apples',done:false}]}",true);
            check(!list().getJSONObject(0).getJSONArray("items").getJSONObject(0).getBoolean("done"));
            check(list().length()==6);
            send("show_image",icon,true);
            send("show_card","{title:'Travel',body:'Train is on time'}",true);
            send("show_emails","{emails:[{sender:'Jo',summary:'Check in by 5pm.',time:'Now',preview:'Private raw text'},{sender:'Pat',summary:'Lunch moved to noon.'}]}",true);
            check(list().getJSONObject(0).getString("topic").equals("New emails"));
            checkDashboard(ctx);
            send("clear_card","{topic:'Icon'}",true);
            send("clear_card","{topic:'Travel'}",true);
            check(!list().getJSONObject(0).getJSONArray("emails").getJSONObject(0).has("preview"));
            send("show_emails","{emails:[{sender:'Jo',subject:'Hello',preview:'Raw'}]}",false);
            send("show_emails","{emails:[{sender:'Jo',summary:'  '}]}",false);
            send("show_emails","{emails:[]}",false);
            check(list().getJSONObject(0).getJSONArray("emails").length()==2);
            send("show_emails","{emails:[{sender:'Max',summary:'Check in before your flight.'}]}",true);
            check(list().length()==7 && list().getJSONObject(0).getJSONArray("emails").length()==1);
            send("clear_card","{topic:'New emails'}",true);
            check(list().length()==6);
            for(int i=0;i<14;i++) send("show_card", "{topic:'test"+i+"',body:'body'}",true);
            check(list().length()==12 && list().getJSONObject(11).getString("topic").equals("test2"));
            checkPriorities(ctx);
            results.putString("stream","PASS: Muse priorities, expiry, capacity, card previews, independent expansion, local greetings, headset, call return and bubble restoration, relative times, portrait spacing, scroll, fade, real bubble tap and summary views, bubble slots, rotation, expiry and clearing, migration, topics, charts, GIF, email summaries, calendar, weather, reminders, checklist persistence, stale taps, dismissal and limit.\n");
            finish(Activity.RESULT_OK,results);
        } catch (Throwable t) {
            results.putString("stream","FAIL: "+android.util.Log.getStackTraceString(t)+"\n");
            finish(Activity.RESULT_CANCELED,results);
        }
    }
}
