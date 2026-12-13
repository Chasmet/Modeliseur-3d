package com.chasmet.modeliseur3d;

import android.content.Context;
import android.graphics.*;
import android.view.MotionEvent;
import android.view.View;
import com.chasmet.modeliseur3d.model.TripoDetailRegion;

/**
 * There is one crop, in coordinates of the original cutout. The camera can
 * zoom and pan independently. No cropped or magnified bitmap is allocated.
 */
public final class TripoDetailSelector extends View {
    private static final int LEFT=1, RIGHT=2, TOP=4, BOTTOM=8, MOVE=16, PAN=32, PINCH=64;
    private static final float MIN=.02001f, MAX_ZOOM=16f;
    private static final int TEAL=0xff46ffe1;
    private final Bitmap image;
    private final Paint brush=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
    private final RectF crop,initial,display=new RectF(),box=new RectF(),down=new RectF();
    private final Path circle=new Path();
    private final float dp;
    private float zoom=1,centerX=.5f,centerY=.5f,fit;
    private float startX,startY,span,pivotX,pivotY;
    private int action;
    private Runnable listener;
    private boolean focused=true,panned;
    private float[] landmarks;
    void guides(float[] points){landmarks=points;invalidate();}
    boolean hasGuides(){return landmarks!=null;}

    public TripoDetailSelector(Context context,Bitmap image,TripoDetailRegion region){
        super(context);
        this.image=image;
        dp=getResources().getDisplayMetrics().density;
        crop=region==null?new RectF(.28f,.045f,.72f,.295f):
                new RectF(region.left,region.top,region.right,region.bottom);
        initial=new RectF(crop);
        setFocusable(true);
        setContentDescription("Cadre du gros plan. Glisse les bords pour le régler. Pince pour zoomer.");
    }
    public TripoDetailRegion region(){
        return new TripoDetailRegion(crop.left,crop.top,crop.right,crop.bottom);
    }
    void observe(Runnable listener){this.listener=listener;}
    int pixelsX(){return Math.round(crop.width()*image.getWidth());}
    int pixelsY(){return Math.round(crop.height()*image.getHeight());}
    float zoom(){return zoom;}
    RectF frame(){return new RectF(box);}
    boolean magnifying(){return action>0&&action<MOVE;}
    private static float clamp(float v,float min,float max){return Math.max(min,Math.min(max,v));}

    @Override protected void onSizeChanged(int w,int h,int oldW,int oldH){
        super.onSizeChanged(w,h,oldW,oldH);
        if(w<=0||h<=0)return;
        float pad=Math.min(dp*20,Math.min(w,h)*.08f);
        fit=Math.min((w-2*pad)/image.getWidth(),(h-2*pad)/image.getHeight());
        if(focused)focusCrop();else update();
    }
    void reset(){crop.set(initial);focusCrop();}
    void focusCrop(){
        focused=true;
        if(fit<=0)return;
        zoom=clamp(.72f*Math.min(getWidth()/(fit*image.getWidth()*crop.width()),
                getHeight()/(fit*image.getHeight()*crop.height())),1,MAX_ZOOM);
        centerX=crop.centerX();centerY=crop.centerY();
        update();
    }
    void overview(){focused=false;zoom=1;centerX=centerY=.5f;update();}
    void zoomBy(float factor){
        focused=false;
        zoom=clamp(zoom*factor,1,MAX_ZOOM);
        centerX=crop.centerX();centerY=crop.centerY();
        update();
    }
    private void update(){
        if(fit<=0)return;
        float w=fit*image.getWidth()*zoom,h=fit*image.getHeight()*zoom;
        // Allow margin above a forehead at row zero, but never lose the photo.
        float x=getWidth()*.5f,y=getHeight()*.5f;
        float free=Math.min(1,(zoom-1)*.65f);
        centerX=clamp(centerX,(1-free)*.5f,1-(1-free)*.5f);
        centerY=clamp(centerY,(1-free)*.5f,1-(1-free)*.5f);
        display.set(x-centerX*w,y-centerY*h,x+(1-centerX)*w,y+(1-centerY)*h);
        box.set(display.left+w*crop.left,display.top+h*crop.top,
                display.left+w*crop.right,display.top+h*crop.bottom);
        invalidate();
        if(listener!=null)listener.run();
    }
    private void stroke(int color,float width){
        brush.setColor(color);brush.setStyle(Paint.Style.STROKE);
        brush.setStrokeWidth(width*dp);brush.setStrokeCap(Paint.Cap.ROUND);
    }
    private void fill(int color){brush.setColor(color);brush.setStyle(Paint.Style.FILL);}
    private void edge(Canvas canvas,float x,float y,float a,float b){
        canvas.drawLine(x,y,x+a,y,brush);canvas.drawLine(x,y,x,y+b,brush);
    }
    @Override protected void onDraw(Canvas canvas){
        super.onDraw(canvas);
        canvas.drawColor(0xff101923);
        if(image.isRecycled()||display.isEmpty())return;
        fill(0xffd5dee4);canvas.drawRect(display,brush);
        fill(Color.WHITE);canvas.drawBitmap(image,null,display,brush);
        fill(0x73070d18);
        canvas.drawRect(display.left,display.top,display.right,box.top,brush);
        canvas.drawRect(display.left,box.bottom,display.right,display.bottom,brush);
        canvas.drawRect(display.left,box.top,box.left,box.bottom,brush);
        canvas.drawRect(box.right,box.top,display.right,box.bottom,brush);
        stroke(0xc0132634,3);canvas.drawRect(box,brush);
        stroke(TEAL,1.4f);canvas.drawRect(box,brush);
        float len=Math.min(17*dp,.25f*Math.min(box.width(),box.height()));
        for(int pass=0;pass<2;pass++){
            stroke(pass==0?0xff113442:Color.WHITE,pass==0?6:3.5f);
            edge(canvas,box.left,box.top,len,len);edge(canvas,box.right,box.top,-len,len);
            edge(canvas,box.left,box.bottom,len,-len);edge(canvas,box.right,box.bottom,-len,-len);
            if(box.width()>94*dp){
                canvas.drawLine(box.centerX()-len/2,box.top,box.centerX()+len/2,box.top,brush);
                canvas.drawLine(box.centerX()-len/2,box.bottom,box.centerX()+len/2,box.bottom,brush);
            }
            if(box.height()>94*dp){
                canvas.drawLine(box.left,box.centerY()-len/2,box.left,box.centerY()+len/2,brush);
                canvas.drawLine(box.right,box.centerY()-len/2,box.right,box.centerY()+len/2,brush);
            }
        }
        if(landmarks!=null&&!magnifying()){
            for(int i=0;i<landmarks.length;i+=2){
                float x=box.left+landmarks[i]*box.width(),y=box.top+landmarks[i+1]*box.height();
                fill(0xe9101c28);canvas.drawCircle(x,y,4.1f*dp,brush);
                fill(0xffffd66f);canvas.drawCircle(x,y,2.7f*dp,brush);
            }
        }
        if(magnifying())loupe(canvas);
    }
    private void loupe(Canvas canvas){
        float r=Math.min(63*dp,Math.min(getWidth(),getHeight())*.207f);
        float x=(action&LEFT)!=0?box.left:(action&RIGHT)!=0?box.right:box.centerX();
        float y=(action&TOP)!=0?box.top:(action&BOTTOM)!=0?box.bottom:box.centerY();
        float cx=x<getWidth()/2f?getWidth()-r-10*dp:r+10*dp;
        float cy=y<getHeight()/2f?getHeight()-r-10*dp:r+10*dp;
        circle.rewind();circle.addCircle(cx,cy,r,Path.Direction.CW);
        int saved=canvas.save();canvas.clipPath(circle);canvas.drawColor(0xff21313e);
        canvas.translate(cx,cy);canvas.scale(2,2);canvas.translate(-x,-y);
        fill(0xffd5dee4);canvas.drawRect(display,brush);
        fill(Color.WHITE);canvas.drawBitmap(image,null,display,brush);
        stroke(0xff09282f,1.7f);canvas.drawRect(box,brush);
        stroke(TEAL,.8f);canvas.drawRect(box,brush);
        canvas.restoreToCount(saved);
        stroke(0xff132c3b,5);canvas.drawCircle(cx,cy,r,brush);
        stroke(Color.WHITE,2);canvas.drawCircle(cx,cy,r,brush);
        stroke(TEAL,1.3f);canvas.drawCircle(cx,cy,4*dp,brush);
    }
    private int hit(float x,float y){
        float slop=24*dp;
        if(x<box.left-slop||x>box.right+slop||y<box.top-slop||y>box.bottom+slop)return PAN;
        float tx=Math.min(slop,box.width()*.28f),ty=Math.min(slop,box.height()*.28f);
        int h=x<=box.left+tx?LEFT:x>=box.right-tx?RIGHT:0;
        int v=y<=box.top+ty?TOP:y>=box.bottom-ty?BOTTOM:0;
        return (h|v)==0?MOVE:h|v;
    }
    private void pinch(MotionEvent e){
        float x=(e.getX(0)+e.getX(1))/2,y=(e.getY(0)+e.getY(1))/2;
        float distance=(float)Math.hypot(e.getX(0)-e.getX(1),e.getY(0)-e.getY(1));
        if(action==PINCH&&span>dp*4&&distance>dp*4){
            zoom=clamp(zoom*distance/span,1,MAX_ZOOM);
            centerX=pivotX+(getWidth()/2f-x)/(fit*zoom*image.getWidth());
            centerY=pivotY+(getHeight()/2f-y)/(fit*zoom*image.getHeight());
            focused=false;update();
        }else{
            pivotX=(x-display.left)/display.width();pivotY=(y-display.top)/display.height();
        }
        span=distance;action=PINCH;invalidate();
    }
    @Override public boolean onTouchEvent(MotionEvent e){
        if(display.isEmpty()||image.isRecycled())return false;
        int event=e.getActionMasked();
        float x=e.getX(),y=e.getY();
        if(event==MotionEvent.ACTION_DOWN){
            if(getParent()!=null)getParent().requestDisallowInterceptTouchEvent(true);
            panned=false;down.set(crop);startX=x;startY=y;action=hit(x,y);invalidate();
        }else if(event==MotionEvent.ACTION_UP||event==MotionEvent.ACTION_CANCEL){
            if(getParent()!=null)getParent().requestDisallowInterceptTouchEvent(false);
            if(event==MotionEvent.ACTION_CANCEL){crop.set(down);update();}
            if(event==MotionEvent.ACTION_UP&&action==PAN&&!panned&&Math.hypot(x-startX,y-startY)<6*dp&&display.contains(x,y)){
                float l=clamp((x-display.left)/display.width()-crop.width()/2,0,1-crop.width());
                float t=clamp((y-display.top)/display.height()-crop.height()/2,0,1-crop.height());
                crop.offsetTo(l,t);bound();update();
            }
            action=0;invalidate();
            if(event==MotionEvent.ACTION_UP)performClick();
        }else if(event==MotionEvent.ACTION_POINTER_UP){
            // A remaining finger must not pull a corner after a pinch.
            action=0;
        }else if(e.getPointerCount()>=2){
            pinch(e);
        }else if(event==MotionEvent.ACTION_MOVE&&action!=0&&action!=PINCH){
            float dx=(x-startX)/display.width(),dy=(y-startY)/display.height();
            if(action==PAN){
                if(!panned&&Math.hypot(x-startX,y-startY)<6*dp)return true;
                panned=true;
                if(zoom==1)return true;
                centerX-=dx;centerY-=dy;startX=x;startY=y;focused=false;
            }else if(action==MOVE){
                crop.set(down);
                crop.offset(clamp(dx,-down.left,1-down.right),clamp(dy,-down.top,1-down.bottom));
            }else{
                if((action&LEFT)!=0)crop.left=clamp(down.left+dx,0,crop.right-MIN);
                if((action&RIGHT)!=0)crop.right=clamp(down.right+dx,crop.left+MIN,1);
                if((action&TOP)!=0)crop.top=clamp(down.top+dy,0,crop.bottom-MIN);
                if((action&BOTTOM)!=0)crop.bottom=clamp(down.bottom+dy,crop.top+MIN,1);
            }
            bound();update();
        }
        return true;
    }
    private void bound(){
        crop.left=Math.max(0,crop.left);crop.top=Math.max(0,crop.top);
        crop.right=Math.min(1,crop.right);crop.bottom=Math.min(1,crop.bottom);
    }
    @Override public boolean performClick(){super.performClick();return true;}
}
