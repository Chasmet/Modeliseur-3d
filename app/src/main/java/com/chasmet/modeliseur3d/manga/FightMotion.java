package com.chasmet.modeliseur3d.manga;

/**
 * Two-person choreography. Coordinates are absolute in a 512 px stage.
 * Key beats are snapped to output frames, even on a short 12 fps clip.
 * The far arm/leg use 0..2 and 6..8, the near ones 3..5 and 9..11.
 */
final class FightMotion {
    static final class Fighter {
        float hipX, hipY, chestX, chestY, headX, headY;
        final float[] x = new float[12], y = new float[12];

        private void point(int at, double px, double py) {
            x[at] = (float)px;
            y[at] = (float)py;
        }

        // Two-segment chain with a projected bend, no stretch beyond full reach.
        private void limb(int at, double tx, double ty, double length, double bend) {
            double dx = tx-x[at], dy = ty-y[at];
            double d = Math.max(.001, Math.hypot(dx,dy));
            double half = Math.min(d*.5, length);
            double off = bend*Math.sqrt(Math.max(0, length*length-half*half));
            point(at+1, x[at]+(dx*half-dy*off)/d, y[at]+(dy*half+dx*off)/d);
            point(at+2, x[at]+dx*(half*2/d), y[at]+dy*(half*2/d));
        }

        // Preserve the artist's elbow direction but constrain both projected arm bones.
        private void constrainArms() {
            for (int i=0; i<=3; i+=3) {
                double dx=x[i+2]-x[i], dy=y[i+2]-y[i];
                double d=Math.max(.001,Math.hypot(dx,dy));
                double u=x[i+1]-x[i], v=y[i+1]-y[i];
                double along=(dx*u+dy*v)/d;
                double off=(dx*v-dy*u)/d;
                // Farther endpoint limits the possible elbow offset from the midpoint.
                double half=d*.5, shift=along-half;
                double reach=Math.hypot(half+Math.abs(shift),off);
                if (reach<=55) continue;
                double factor=Math.max(0,(55-half)/(reach-half));
                point(i+1, x[i]+dx*.5+(u-dx*.5)*factor, y[i]+dy*.5+(v-dy*.5)*factor);
            }
        }

        private void mirror() {
            hipX = 512-hipX;
            chestX = 512-chestX;
            headX = 512-headX;
            for (int i=0;i<12;i++) x[i] = 512-x[i];
        }
    }

    static final class Shot {
        Fighter hero, rival;
        float hitX, hitY, impact;
        int target;
    }

    private static final int JAB=0, CROSS=1, BODY=2, LOW=3, FLY=4, MISS=5;
    private static final class Beat {
        final int time, attacker, move;
        Beat(int time, int attacker, int move) {
            this.time=time;
            this.attacker=attacker;
            this.move=move;
        }
    }
    private static final Beat[][] ROUTINES = {
        {new Beat(4,0,JAB),new Beat(10,0,BODY), new Beat(17,0,CROSS)},
        {new Beat(6,0,LOW),new Beat(17,0,FLY)},
        {new Beat(5,1,MISS),new Beat(10,0,BODY),new Beat(17,1,CROSS)}
    };

    private static double ease(double t) {
        t=Math.min(1,Math.max(0,t));
        return t*t*(3-2*t);
    }

    private static double pulse(double t,double peak,double in,double out) {
        return t < peak ? ease(1+(t-peak)/in) : ease(1-(t-peak)/out);
    }

    private static double mix(double a,double b,double weight) {
        return a+(b-a)*weight;
    }

    private static final class Action {
        double extend, wind, recoil, bodyHit, evade, rise, crouch, chamber, press;
        int move = JAB;
        void apply(Beat beat, double t, boolean attack) {
            if (!attack) {
                if (beat.move==MISS) {
                    evade=pulse(t,.25,2.4,3);
                } else {
                    if (beat.move==LOW) press=pulse(t,-.6,4.0,2.1);
                    double strength=beat.move==JAB ? .6 : 1;
                    double flinch=pulse(t,1.3,1.3,beat.move==CROSS||beat.move==FLY ? 4.8 : 3.2);
                    recoil+=strength*flinch;
                    if (beat.move==BODY||beat.move==LOW) bodyHit+=flinch;
                }
                return;
            }
            boolean kick=beat.move==LOW||beat.move==FLY;
            if (t < (kick ? -5 : -3.2) || t > (kick ? 5 : 3.2)) return;
            move=beat.move;
            extend=pulse(t,0,kick ? 2.7 : 2.0,kick ? 3.0 : 2.65);
            wind=pulse(t,kick ? -2.7 : -1.65,kick ? 2.3 : 1.55,kick ? 2.35 : 1.65);
            if (kick) {
                chamber=pulse(t,-.25,4.0,4.75);
                crouch=13*pulse(t,-3.65,1.35,1.5)+9*pulse(t,3.8,1.4,1.2);
                if (move==FLY) {
                    double u=(t+.1)/3.3;
                    rise=58*Math.max(0,1-u*u);
                }
            }
        }
    }

    private static Fighter pose(Action a, double time, int side) {
        Fighter f=new Fighter();
        double breathing = Math.sin(time*Math.PI/6+side*2);
        double e=a.extend, w=a.wind, r=a.recoil, b=a.bodyHit, dodge=a.evade;
        boolean kick = a.move==LOW || a.move==FLY;
        boolean body = a.move==BODY;
        boolean far = a.move==JAB || a.move==MISS;
        double run = kick ? 46 : far ? 14 : 20;
        double px=151+2*breathing+15*a.press+run*e-13*w-16*r+10*dodge;
        double py=292+3*breathing+9*a.press+7*w+13*b+8*r+34*dodge+a.crouch-a.rise
                +(body ? 16 : kick ? -5 : 5)*e;
        double pitch=.18+.18*a.press+.03*breathing-.28*w+(kick ? -.70 : far ? .19 : .38)*e
                -.70*r+1.23*b+.72*dodge;
        double cx=px+76*Math.sin(pitch), cy=py-76*Math.cos(pitch);
        double hx=cx+10+24*Math.sin(pitch)-13*r+10*b, hy=cy-36+5*Math.sin(pitch)+12*b+12*dodge;
        f.hipX=(float)px; f.hipY=(float)py;
        f.chestX=(float)cx; f.chestY=(float)cy;
        f.headX=(float)hx; f.headY=(float)hy;
        double twist=17-(far ? 3 : 31)*e+7*w;
        for(int limb=0;limb<2;limb++) {
            boolean front=limb==1;
            double sign=front ? -1 : 1;
            int arm=3*limb;
            double sx=cx+sign*twist, sy=cy+sign*(3-8*e);
            f.point(arm,sx,sy);
            double pull=(front!=far ? 26*w : 0);
            double wristX=cx+(front ? 24 : 70)-pull-29*r-22*b+12*dodge;
            double wristY=cy+(front ? -10 : -1)+pull+18*r+26*b-16*dodge;
            if (kick) {
                wristX-=e*(front ? 93 : 24);
                wristY+=e*(front ? 32 : 6);
            }
            // In guard the forearm is angled towards the camera.
            f.point(arm+1,sx+(front ? 0 : 13)-pull*.8-r*27-(kick?e*47:0),sy+43-7*dodge);
            f.point(arm+2,wristX,wristY);
            int leg=arm+6;
            f.point(leg,px+sign*(9-(kick?18:0)*e),py+sign*2);
            double ankleX=151+sign*46;
            double ankleY=395;
            if (!front && kick) {
                ankleX+=a.chamber*40;
                ankleY-=a.chamber*80;
            } else if (front) {
                // Pivot on the rear toes, then tuck that leg behind the airborne kick.
                double heel=e*(kick ? 20 : 6);
                ankleX+=heel*.65-0.18*a.rise;
                ankleY-=heel*1.05+a.rise*1.52;
            }
            f.limb(leg,ankleX,ankleY,62,front ? -.78 : -1);
        }
        return f;
    }

    private static void strike(Fighter a,Fighter defender,Action move,int side,Shot shot) {
        boolean kick=move.move==LOW || move.move==FLY;
        boolean body=move.move==LOW || move.move==BODY;
        boolean miss=move.move==MISS;
        boolean far=move.move==JAB || miss;
        double amount=move.extend;
        int limb=kick ? 6 : far ? 0 : 3;
        // Both models still face right here. Reflect the target into attacker space.
        double x=512-(body ? (defender.chestX+defender.hipX)*.5+17 : defender.headX+21);
        double y=body ? defender.chestY+31 : defender.headY+2;
        if(miss) {x=296; y=167;}
        // Release the hand from the point of contact instead of tracking a recoiling face.
        if (shot.impact>0 && shot.impact<1 && shot.target==1-side && !miss) {
            x=side==0 ? shot.hitX : 512-shot.hitX;
            y=shot.hitY;
        }
        if(amount>=.999 && !miss) {
            shot.hitX=(float)(side==0 ? x : 512-x);
            shot.hitY=(float)y;
        }
        double tx=mix(a.x[limb+2],x-(kick ? 18 : 13),amount);
        double ty=mix(a.y[limb+2],y+(kick ? 6 : 0),amount);
        if(kick) {
            ty-=22*4*amount*(1-amount);
            a.limb(limb,tx,ty,62,-1);
        } else {
            double ex=a.x[limb+1], ey=a.y[limb+1];
            a.limb(limb,tx,ty,55,.75);
            double blend=ease(amount*1.35);
            a.point(limb+1,mix(ex,a.x[limb+1],blend),mix(ey,a.y[limb+1],blend));
        }
    }

    static Shot at(int mode,int frame,int count) {
        if(count<=0 || mode<0 || mode>=ROUTINES.length) throw new IllegalArgumentException();
        Shot result=new Shot();
        Action[] actions={new Action(),new Action()};
        int impactTime=-1;
        for (Beat beat:ROUTINES[mode]) {
            int moment=Math.round(beat.time*count/24f);
            double delta=(frame-moment)*24.0/count;
            actions[beat.attacker].apply(beat,delta,true);
            actions[1-beat.attacker].apply(beat,delta,false);
            int age=frame-moment;
            if(beat.move!=MISS && age>=0 && age<4) {
                result.target=1-beat.attacker;
                result.impact=(float)Math.pow(1-age*.25,2);
                impactTime=moment;
            }
        }
        if (impactTime>=0 && impactTime!=frame) {
            Shot contact=at(mode,impactTime,count);
            result.hitX=contact.hitX;
            result.hitY=contact.hitY;
        }
        double time=frame*24.0/count;
        result.hero=pose(actions[0],time,0);
        result.rival=pose(actions[1],time,1);
        if(actions[0].extend>0) strike(result.hero,result.rival,actions[0],0,result);
        if(actions[1].extend>0) strike(result.rival,result.hero,actions[1],1,result);
        result.hero.constrainArms();
        result.rival.constrainArms();
        result.rival.mirror();
        return result;
    }

    private FightMotion() {}
}
