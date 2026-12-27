package com.chasmet.modeliseur3d.manga;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import com.chasmet.modeliseur3d.manga.FightMotion.Fighter;
import com.chasmet.modeliseur3d.manga.FightMotion.Shot;

/** Inked articulation in stage coordinates. Near and far limbs have separate depth layers. */
final class FightPainter {
    private static final int INK=0xff11162c, SHADOW=0xff212342, LIGHT=0xff475576;
    private static final int WRAP=0xffe6eced, WHITE=0xfffff7df, GOLD=0xffffc149;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Path path = new Path();
    private final Bitmap stage;
    private final Bitmap[] heads;
    private Canvas c;
    private int cloth, dark, accent;
    private float time;

    FightPainter(Bitmap stage, Bitmap[] heads) {
        this.stage=stage;
        this.heads=heads;
        p.setStrokeJoin(Paint.Join.ROUND);
        p.setStrokeCap(Paint.Cap.ROUND);
    }

    private void brush(int color, float weight) {
        p.setColor(color);
        p.setStyle(weight > 0 ? Paint.Style.STROKE : Paint.Style.FILL);
        if (weight>0) p.setStrokeWidth(weight);
    }

    private void shape(int color, float stroke, float... xy) {
        path.reset();
        path.moveTo(xy[0],xy[1]);
        for(int i=2;i<xy.length;i+=2) path.lineTo(xy[i],xy[i+1]);
        path.close();
        brush(color,0);
        c.drawPath(path,p);
        if(stroke>0) {
            brush(INK,stroke);
            c.drawPath(path,p);
        }
    }

    private void oval(int color, float x,float y,float a,float b) {
        brush(color,0); c.drawOval(new RectF(x-a,y-b,x+a,y+b),p);
    }

    private void line(int color,float w,float x,float y,float xx,float yy) {
        brush(color,w); c.drawLine(x,y,xx,yy,p);
    }

    private static float angle(float x, float y) {
        return (float)Math.toDegrees(Math.atan2(y,x));
    }

    private void link(Fighter f,int i,boolean near,boolean leg,boolean lower) {
        float dx=f.x[i+1]-f.x[i], dy=f.y[i+1]-f.y[i];
        float length=(float)Math.hypot(dx,dy);
        float a=leg?(lower?14:19):(lower?11:14);
        float b=lower?(leg?9:7):(leg?13:10);
        int color=leg?(near?0xff29314e:0xff20223c):(near?cloth:dark);
        if(lower) color=near?0xff303751:SHADOW;
        c.save(); c.translate(f.x[i],f.y[i]); c.rotate(angle(dx,dy));
        float k=length*.56f;
        shape(color,2.1f,-a*.7f,-a*.6f,1,-a,k,-a*.87f,length-3,-b-2,length+4,-b*.65f,
                length+5,b*.7f,length-2,b+1,k,a+1,3,a,-a*.68f,a*.69f);
        shape(leg||lower?0xff171933:dark,0,-a*.48f,a*.51f,k*.7f,a*.2f,k*.4f,a*.54f,
                length-1,b*.2f,length+2,b*.7f,k,a,3,a-1);
        shape(near?(leg||lower?LIGHT:accent):0x35ffffff,0,0,-a+1,k,-a*.86f+1,8,-a*.53f,13,-a*.34f,1,-a*.4f);
        if(lower) {
            shape(near?WRAP:0xff94a9bb,1.3f,k-2,-a*.88f,length,-b-1,length+1,b,k+2,a);
            for(int j=1;j<4;j++) {
                float v=k+(length-k)*j*.24f;
                line(0xff5e6c88,1,v-3,-b,v+2,b);
            }
            shape(dark,1.5f,4,-a,k*.65f,-a*.9f,k-3,-a*.5f,k*.45f,a*.25f,1,a*.32f);
        } else {
            shape(INK,0,4,a*.54f,k*.7f,-a*.6f,k*.4f,1,k+3,-1);
            line(INK,1.35f,length-9,b-1,length*.7f,0);
            if(!leg) {
                shape(SHADOW,1.3f,length-12,-b-2,length-5,-b-1,length-2,b+1,length-9,b+1);
                line(accent,1.5f,length-8,-b,length-6,b-1);
            }
        }
        c.restore();
    }

    private void arm(Fighter f,int i,boolean near) {
        link(f,i,near,false,false);
        link(f,i+1,near,false,true);
        c.save();
        c.translate(f.x[i+2],f.y[i+2]);
        c.rotate(angle(f.x[i+2]-f.x[i+1],f.y[i+2]-f.y[i+1]));
        shape(SHADOW,2,-3,-7,4,-11,15,-9,19,-4,18,6,9,10,-2,7);
        shape(near?cloth:dark,1.4f,2,-7,7,-10,15,-8,17,-4,13,2,5,1);
        line(WHITE,1.5f,6,-8,13,-7);
        shape(LIGHT,1.3f,4,0,12,2,13,6,6,8,2,5);
        for(int n=0;n<3;n++) line(INK,1,13+n*1.6f,-3+n*3,17,-2+n*3);
        c.restore();
    }

    private void leg(Fighter f,int i,boolean near,int dir) {
        link(f,i,near,true,false);
        link(f,i+1,near,true,true);
        c.save(); c.translate(f.x[i+2],f.y[i+2]);
        float lift=Math.min(1,Math.max(0,(390-f.y[i+2])/75f));
        c.rotate(lift*(angle(f.x[i+2]-f.x[i+1],f.y[i+2]-f.y[i+1])-90f));
        c.scale(dir,1);
        shape(near?SHADOW:INK,2,-10,-10,7,-10,10,1,25,7,26,13,19,15,-11,14,-12,7);
        shape(near?cloth:dark,1.1f,-9,-8,6,-7,9,1,18,6,0,4,-6,9);
        line(WRAP,2,-8,11,22,12);
        line(WHITE,1,3,1,8,-1);
        c.restore();
    }

    private void rivalHead() {
        // Profile of the original masked sparring partner.
        shape(0xff252040,2,-20,9,-30,-7,-24,-6,-37,-21,-14,-18,-21,-30,3,-22,
                12,-27,23,-11,18,7,12,21,-4,23);
        shape(0xff634e8b,0,-26,-17,-3,-17,-12,-24,14,-12,0,-13,-10,-9);
        shape(WRAP,2,-13,-10,19,-13,23,1,17,5,16,15,7,23,-7,15,-14,3);
        shape(0xff8e95b4,0,-12,-7,1,2,-4,14,-9,7);
        shape(INK,1,-10,-4,6,-1,18,-6,13,4,4,7,-6,1);
        line(0xffff594b,2.2f,7,3,14,0);
        shape(0xffb0284a,1,-11,-12,-14,-28,-1,-13,4,-3);
        shape(0xffef4459,1.2f,11,-11,22,-24,18,-9,12,-4);
        line(INK,1.7f,3,13,12,10);
        line(INK,1,4,17,10,15);
    }

    private void person(Fighter f, boolean hero, int face) {
        int dir=hero?1:-1;
        cloth=hero?0xfff58a26:0xff6a4c99;
        dark=hero?0xffac4220:0xff392951;
        accent=hero?0xffffd15e:0xffb69aed;
        float tilt=angle(f.chestX-f.hipX,f.chestY-f.hipY)+90;
        float flutter=7*(float)Math.sin(time*1.2f);
        c.save(); c.translate(f.chestX,f.chestY-5); c.scale(dir,1);
        shape(hero?0xff11817f:0xffbd2245,1.7f,8,0,-24,-4,-57,-10+flutter,
                -94,5-flutter,-76,3-flutter,-88,15-flutter,-54,2+flutter,-26,14,4,10);
        shape(hero?0xff54dfc2:0xffff5361,0,-23,0,-57,-7+flutter,-79,1-flutter,-52,-2+flutter);
        c.restore();
        leg(f,6,false,dir);
        arm(f,0,false);
        leg(f,9,true,dir);
        line(INK,23,f.chestX,f.chestY,f.headX,f.headY);
        c.save();
        c.translate(f.hipX,f.hipY); c.rotate(tilt); c.scale(dir,1);
        shape(SHADOW,2.5f,-20,6,-28,-65,-24,-82,-9,-88,13,-85,26,-76,23,-49,17,-13,20,7);
        shape(LIGHT,0,-10,-77,14,-70,18,-45,10,-49,14,-23,2,-27);
        shape(cloth,2.2f,-23,-86,-8,-83,3,-60,-5,-26,0,-8,-18,-8,-28,3,-21,-32,-33,-67);
        shape(dark,0,-26,-58,-4,-40,-17,-42,-6,-28,-10,-11,-20,-10,-18,-30);
        shape(cloth,2,13,-83,28,-77,24,-47,20,-28,24,-13,14,-8,13,-38,17,-59);
        line(accent,2,-6,-71,-1,-58);
        line(WHITE,1,-2,-51,-7,-28);
        shape(INK,1.8f,-23,-15,21,-16,23,-5,-22,-3);
        shape(GOLD,1,6,-14,16,-14,16,-7,6,-6);
        shape(hero?0xff0f7a7a:0xffbf2143,2,-30,-89,-8,-81,20,-88,21,-77,5,-69,-16,-73);
        line(hero?0xff5ae2cb:0xffff696a,2,-16,-82,4,-78);
        c.restore();
        c.save(); c.translate(f.headX,f.headY); c.rotate(tilt*.57f); c.scale(dir,1);
        if(hero) {
            brush(WHITE,0);
            c.drawBitmap(heads[face],null,new RectF(-46,-51,46,29),p);
        } else rivalHead();
        c.restore();
        arm(f,3,true);
    }

    private void burst(Shot s) {
        if(s.impact<=0) return;
        c.save();
        c.translate(s.hitX,s.hitY);
        c.rotate(time*13);
        float scale=.42f+.63f*s.impact;
        c.scale(scale,scale);
        for(int i=0;i<15;i++) {
            c.rotate(24);
            float len=33+(i*43)%59;
            shape(0xeaff9d22,0,-8,1,0,-len,8,1);
            shape(0xfffffbd1,0,-4,3,0,-len*.8f,5,1);
            line(WHITE,2,0,-len-7,1,-len-13);
        }
        oval(0xffffffff,0,0,17,17);
        c.restore();
    }

    private void trail(Fighter a,Fighter b,int color) {
        for(int i=2;i<12;i+=3) {
            float x=a.x[i],y=a.y[i],dx=x-b.x[i],dy=y-b.y[i];
            if(dx*dx+dy*dy<790) continue;
            shape(color,0,b.x[i]-dy*.018f,b.y[i]+dx*.018f,x-dy*.104f,y+dx*.104f,
                    x+dy*.104f,y-dx*.104f);
            line(0xceffffff,1.5f,x-dy*.05f,y+dx*.05f,b.x[i],b.y[i]);
        }
    }

    Bitmap frame(int mode,int index,int count,int tint) {
        Bitmap image=Bitmap.createBitmap(512,512,Bitmap.Config.ARGB_8888);
        c=new Canvas(image);
        time=24f*index/count;
        Shot s=FightMotion.at(mode,index,count), prev=FightMotion.at(mode,Math.max(0,index-1),count);
        brush(WHITE,0);
        c.drawBitmap(stage,null,new RectF(-12,-12,524,524),p);
        if(tint!=0) c.drawColor(tint);
        c.save();
        float impact=s.impact;
        float camera=1.05f+.07f*impact;
        c.translate(256+impact*4*(index%2==0?1:-1),256-impact*2);
        c.scale(camera,camera); c.translate(-256,-256);
        oval(0x59231332,s.hero.hipX,408,85,10);
        oval(0x59231332,s.rival.hipX,408,85,10);
        trail(s.hero,prev.hero,0x9900cfde); trail(s.rival,prev.rival,0xaaff4845);
        if(impact>.1f) {
            c.save(); c.translate(s.hitX,s.hitY);
            for(int j=0;j<44;j++) {
                c.rotate(8.17f);
                shape(0x90ffffff,0,125+(17*j)%130,0,560,-7,560,6);
            }
            c.restore();
        }
        int face = s.target==0 && impact>.05f ? 2 : (impact>.3f ? 1 : 0);
        if(s.target==0) {
            person(s.hero,true,face);
            person(s.rival,false,0);
        } else {
            person(s.rival,false,0);
            person(s.hero,true,face);
        }
        burst(s);
        c.restore();
        return image;
    }
}
