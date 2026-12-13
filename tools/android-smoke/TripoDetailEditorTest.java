package com.chasmet.modeliseur3d;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.RectF;
import android.os.Looper;
import android.view.*;
import android.widget.*;
import com.chasmet.modeliseur3d.model.TripoDetailRegion;
import java.util.concurrent.*;
import org.junit.*;
import org.junit.runner.RunWith;
import org.robolectric.*;
import org.robolectric.annotation.*;
import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

@RunWith(RobolectricTestRunner.class)
@Config(sdk=28,qualifiers="fr-rFR-normal-port-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
public class TripoDetailEditorTest {
    private final TripoDetailRegion region=new TripoDetailRegion(.49f,0,.66f,.14f);
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private TripoDetailSelector view;
    private Bitmap image;

    @Before public void setup(){
        image=Bitmap.createBitmap(640,1024,Bitmap.Config.ARGB_8888);
        image.eraseColor(0xff898989);
        view=new TripoDetailSelector(RuntimeEnvironment.getApplication(),image,region);
        size(view,360,450);
    }
    @After public void close(){
        worker.shutdownNow();if(!image.isRecycled())image.recycle();
    }
    private static void size(View v,int w,int h){
        v.measure(View.MeasureSpec.makeMeasureSpec(w,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h,View.MeasureSpec.EXACTLY));
        v.layout(0,0,w,h);
    }
    private void event(int action,float x,float y){
        MotionEvent e=MotionEvent.obtain(0,10,action,x,y,0);
        try{assertTrue(view.onTouchEvent(e));}finally{e.recycle();}
    }
    private void fingers(int action,float a,float b){
        MotionEvent.PointerCoords l=new MotionEvent.PointerCoords(),r=new MotionEvent.PointerCoords();
        l.x=a;r.x=b;l.y=r.y=215;
        MotionEvent.PointerProperties u=new MotionEvent.PointerProperties(),v=new MotionEvent.PointerProperties();
        u.id=0;v.id=1;u.toolType=v.toolType=MotionEvent.TOOL_TYPE_FINGER;
        MotionEvent e=MotionEvent.obtain(0,10,action,2,new MotionEvent.PointerProperties[]{u,v},
                new MotionEvent.PointerCoords[]{l,r},0,0,1,1,0,0,0,0);
        try{assertTrue(view.onTouchEvent(e));}finally{e.recycle();}
    }
    private static TextView button(View v,String label){
        if(v instanceof TextView&&((TextView)v).getText().toString().contains(label))return (TextView)v;
        if(v instanceof ViewGroup){
            ViewGroup group=(ViewGroup)v;
            for(int i=0;i<group.getChildCount();i++){
                TextView result=button(group.getChildAt(i),label);if(result!=null)return result;
            }
        }
        return null;
    }
    @Test public void initialFrameIsLargeWithClearanceEvenOnTopRow(){
        RectF frame=view.frame();
        assertTrue(frame.width()>210&&frame.top>=24&&frame.bottom<430);
        assertTrue(view.zoom()>4);
        view.overview();assertEquals(1,view.zoom(),0);assertTrue(view.frame().width()<60);
        view.focusCrop();assertEquals(frame.width(),view.frame().width(),.1f);
        view.zoomBy(99);assertEquals(16,view.zoom(),0);
        view.zoomBy(.001f);assertEquals(1,view.zoom(),0);
        assertEquals(region.cacheKey(),view.region().cacheKey());
    }
    @Test public void pinchAndRemainingFingerDoNotMoveCrop(){
        float base=view.zoom();
        event(MotionEvent.ACTION_DOWN,130,215);
        fingers(MotionEvent.ACTION_POINTER_DOWN|256,130,230);
        fingers(MotionEvent.ACTION_MOVE,95,265);
        fingers(MotionEvent.ACTION_POINTER_UP|256,95,265);
        event(MotionEvent.ACTION_MOVE,210,212);event(MotionEvent.ACTION_UP,210,212);
        assertTrue(view.zoom()>base*1.6f);assertEquals(region.cacheKey(),view.region().cacheKey());
    }
    @Test public void cornersUseDeltaLoupeCancelAndMinimumSize(){
        RectF r=view.frame();
        event(0,r.left+11,r.bottom-7);assertTrue(view.magnifying());
        event(2,r.left+11,r.bottom-7);assertEquals(region.cacheKey(),view.region().cacheKey());
        event(2,r.right+99,-100);
        assertTrue(view.region().right-view.region().left>=.02f);
        assertTrue(view.region().bottom-view.region().top>=.02f);
        event(3,0,0);assertFalse(view.magnifying());assertEquals(region.cacheKey(),view.region().cacheKey());
        event(0,r.right,r.centerY());event(2,r.right+20,r.centerY());event(1,r.right+20,r.centerY());
        assertTrue(view.region().right>region.right);assertEquals(region.bottom,view.region().bottom,0);
        view.reset();assertEquals(region.cacheKey(),view.region().cacheKey());
    }
    @Test public void panDoesNotRepositionOnReleaseAndMoveStaysInPhoto(){
        RectF r=view.frame();
        event(0,10,25);event(2,27,65);event(1,27,65);
        assertEquals(region.cacheKey(),view.region().cacheKey());
        assertNotEquals(r.left,view.frame().left,.1f);
        r=view.frame();event(0,r.centerX(),r.centerY());event(2,5000,9000);event(1,5000,9000);
        assertEquals(1,view.region().right,.0001f);assertEquals(1,view.region().bottom,.0001f);
    }
    @Test public void rotatedEditorKeepsSelectionAndDetailAction() {
        boolean[] saved={false};
        TripoDetailEditor editor=new TripoDetailEditor(RuntimeEnvironment.getApplication(),image,region,worker,
                (box,face)->{assertFalse(face);saved[0]=true;},()->{});
        for(int[] s:new int[][]{{360,730},{640,315},{320,480},{412,840}}){
            size(editor,s[0],s[1]);
            assertTrue(editor.selector.getHeight()>=150);
            assertTrue(button(editor,"Valider le visage").getWidth()>100);
            assertTrue(button(editor,"Rétablir").getHeight()>=48);
            assertEquals(region.cacheKey(),editor.selector.region().cacheKey());
        }
        button(editor,"Autre détail").performClick();assertTrue(saved[0]);
    }
    @Test public void blankImageIsNotConfirmedAndCancelNeverSaves() throws Exception {
        try(var owner=Robolectric.buildActivity(Activity.class).setup()){
            var dialog=TripoDetailEditor.show(owner.get(),image,region,worker,(box,face)->fail("Annulation"));
            View panel=dialog.getWindow().getDecorView();
            button(panel,"Repères").performClick();
            worker.submit(()->{}).get(40,TimeUnit.SECONDS);
            shadowOf(Looper.getMainLooper()).idle();
            assertNotNull(button(panel,"Visage non confirmé"));
            button(panel,"Annuler").performClick();shadowOf(Looper.getMainLooper()).idle();
            assertFalse(dialog.isShowing());assertTrue(image.isRecycled());
        }
    }
}
