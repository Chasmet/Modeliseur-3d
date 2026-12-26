package com.chasmet.modeliseur3d;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.*;

/** Shared, accessible component palette for the two local engines. */
final class SyncDesign {
    static final int NAVY=0xff10283a,TEAL=0xff087b73,VIOLET=0xff7050a7,BG=0xffedf2f8,INK=0xff182336,MUTED=0xff4a5b70,WHITE=0xffffffff,LINE=0xffd5e0e9;
    final Context c;SyncDesign(Context c){this.c=c;}
    int dp(float x){return Math.round(x*c.getResources().getDisplayMetrics().density);}
    GradientDrawable bg(int color,int radius,int stroke){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(radius));if(stroke!=0)d.setStroke(dp(1),stroke);return d;}
    LinearLayout column(){LinearLayout l=new LinearLayout(c);l.setOrientation(LinearLayout.VERTICAL);return l;}
    LinearLayout row(){LinearLayout l=new LinearLayout(c);l.setOrientation(LinearLayout.HORIZONTAL);l.setGravity(Gravity.CENTER_VERTICAL);return l;}
    TextView text(String value,int sp,int color,boolean bold){TextView t=new TextView(c);t.setText(value);t.setTextSize(sp);t.setTextColor(color);if(bold)t.setTypeface(Typeface.DEFAULT,Typeface.BOLD);return t;}
    void add(LinearLayout parent,View child,int margin){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,-2);lp.topMargin=dp(margin);parent.addView(child,lp);}
    void weight(LinearLayout parent,View child,int left){LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(0,-2,1);lp.leftMargin=dp(left);parent.addView(child,lp);}
    void pad(View v,int horizontal,int vertical){v.setPadding(dp(horizontal),dp(vertical),dp(horizontal),dp(vertical));}
    void click(View v,int color,int radius,Runnable handler){v.setBackground(new RippleDrawable(ColorStateList.valueOf(0x22087b73),bg(color,radius,0),null));v.setClickable(true);v.setFocusable(true);v.setOnClickListener(w->handler.run());}
    LinearLayout card(){LinearLayout l=column();pad(l,14,12);l.setBackground(bg(WHITE,16,LINE));l.setElevation(dp(2));return l;}
    Button action(String s,int color,int text,Runnable run){Button b=new Button(c);b.setAllCaps(false);b.setText(s);b.setTextSize(15);b.setTextColor(new ColorStateList(new int[][]{{-android.R.attr.state_enabled},{}},new int[]{0xff6d7782,text}));b.setMinHeight(dp(48));pad(b,12,8);b.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33ffffff),bg(color,12,0),null));b.setOnClickListener(v->run.run());return b;}
    ImageView icon(int icon,int tint,int size){ImageView v=new ImageView(c);v.setImageResource(icon);v.setColorFilter(tint);v.setLayoutParams(new LinearLayout.LayoutParams(dp(size),dp(size)));return v;}
    TextView badge(String text,int ink,int color){TextView t=text(text,12,ink,true);pad(t,9,4);t.setBackground(bg(color,20,0));return t;}
    LinearLayout engine(String title,String subtitle,String mark,int accent,int icon,Runnable run){LinearLayout l=row();pad(l,12,12);l.setMinimumHeight(dp(112));click(l,WHITE,16,run);l.setElevation(dp(2));LinearLayout symbol=column();symbol.setGravity(Gravity.CENTER);symbol.setBackground(bg(accent==VIOLET?0xffefe7fb:0xffe0f6f3,15,0));symbol.addView(icon(icon,accent,38));l.addView(symbol,new LinearLayout.LayoutParams(dp(64),dp(68)));LinearLayout labels=column();LinearLayout.LayoutParams labelp=new LinearLayout.LayoutParams(0,-2,1);labelp.leftMargin=dp(12);l.addView(labels,labelp);labels.addView(text(title,21,INK,true));add(labels,text(subtitle,13,MUTED,false),3);TextView b=badge(mark,accent,accent==VIOLET?0xffeee5fc:0xffe0f6ed);LinearLayout.LayoutParams bp=new LinearLayout.LayoutParams(-2,-2);bp.topMargin=dp(7);labels.addView(b,bp);l.addView(text("›",28,MUTED,false));l.setContentDescription(title+", "+subtitle+", "+mark);return l;}
    LinearLayout tool(String title,int drawable,Runnable run){LinearLayout l=column();pad(l,12,12);l.setMinimumHeight(dp(86));click(l,WHITE,14,run);l.setElevation(dp(1));l.addView(icon(drawable,TEAL,26));add(l,text(title,15,INK,true),5);l.setContentDescription(title);return l;}
    ScrollView scroll(LinearLayout contents){ScrollView s=new ScrollView(c);s.setBackgroundColor(BG);s.setFillViewport(true);s.setClipToPadding(false);s.addView(contents,new ScrollView.LayoutParams(-1,-2));return s;}
}
