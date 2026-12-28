package local.cue;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.content.res.Configuration;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.hardware.display.*;
import android.hardware.input.InputManager;
import android.media.*;
import android.media.projection.*;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.ByteOrder;
import static android.view.WindowManager.LayoutParams.*;

public final class GuideService extends Service {
    static volatile boolean running;
    private static final String CHANNEL="guide_status",STOP="local.cue.STOP";
    private final Handler ui=new Handler(Looper.getMainLooper());
    private final Vision vision=new Vision();
    private Scene scene;
    private Coach coach;
    private final ViewMode views=new ViewMode();
    private Calibration matchProfile,watchProfile;
    private int view,displayMode;
    private void switchView(int next){
        if(next==view)return;
        view=next;liveAim=null;
        Calibration profile=next==ViewMode.SPECTATOR?watchProfile:next==ViewMode.PLAYER?matchProfile:null;
        coach=profile==null?null:new Coach(profile);
        scene=new Scene(profile);
        if(drive!=null)drive=new Drive(drive.model,matchProfile!=null&&view==ViewMode.PLAYER);
    }
    private volatile Drive drive;
    private String forceLabel="预览 78%";
    private long imageBase,clockBase;
    private SharedPreferences prefs;
    private String learning="",review="";
    private long reviewUntil;
    private Vision.Read latest;
    private HandlerThread worker,probeThread;
    private Handler probe;
    private volatile Vision.Read liveBoard,liveAim;
    private volatile boolean fullBusy;
    private volatile long targetNs=82000000L;
    private long captureNs,probeUntil,redrawTime,fastUntil;
    private boolean hadBar;
    private int probeErrors;
    private Handler frames;
    private MediaProjection projection;
    private VirtualDisplay mirror;
    private ImageReader reader;
    private Context windowContext;
    private WindowManager wm;
    private Layer layer;
    private TextView badge,side;
    private LinearLayout bar;
    private AutoRecorder recorder;
    private int mode,choice;
    private boolean stopping,alertNow;
    private String recording="",current="等待球桌";
    private Vision.Read shown;
    private Physics.Result prediction;
    private long analysisNs;
    private WindowManager.LayoutParams chip;
    private int screenW,screenH,w,h;
    private int[] pixels;
    private volatile int power=1;
    private volatile boolean ended;
    private long last;
    private String lastLabel="";
    private int errorCount;
    private boolean receiverAdded;
    private final BroadcastReceiver lock=new BroadcastReceiver(){
        @Override public void onReceive(Context c,Intent i){if(Intent.ACTION_SCREEN_OFF.equals(i.getAction()))requestStop();}
    };
    private final MediaProjection.Callback projectionCallback=new MediaProjection.Callback(){
        @Override public void onStop(){requestStop();}
        @Override public void onCapturedContentResize(int width,int height){
            if(width>height || (height>0&&Math.abs(width/(float)height-screenW/(float)screenH)>.03f))
                fail("画面尺寸变了，请竖屏重新启动并共享整个屏幕");
        }
    };
    @Override public IBinder onBind(Intent intent){return null;}
    void fail(String message){
        if(ended)return;
        Toast.makeText(this,message,Toast.LENGTH_LONG).show();requestStop();
    }
    private Notification notification(){
        NotificationManager nm=getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL,"辅助线运行状态",NotificationManager.IMPORTANCE_LOW));
        int flags=PendingIntent.FLAG_UPDATE_CURRENT|PendingIntent.FLAG_IMMUTABLE;
        PendingIntent open=PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class),flags);
        PendingIntent stop=PendingIntent.getService(this,1,new Intent(this,GuideService.class).setAction(STOP),flags);
        Notification.Builder b=new Notification.Builder(this,CHANNEL)
            .setContentTitle("台球瞄线正在分析屏幕").setContentText(mode==0?(drive==null?"轻点右侧调整力度，长按结束":"自动读取左侧力度条，长按结束"):mode==1?"自动录制完整竖屏和力度条，长按结束":"自动录制球桌区域，长按结束")
            .setSmallIcon(R.drawable.ic_status).setContentIntent(open).setOngoing(true)
            .addAction(new Notification.Action.Builder((android.graphics.drawable.Icon)null,"停止",stop).build());
        if(Build.VERSION.SDK_INT>=31)b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        return b.build();
    }
    @Override public int onStartCommand(Intent i,int flags,int id){
        if(i==null||STOP.equals(i.getAction())){requestStop();return START_NOT_STICKY;}
        if(running||ended)return START_NOT_STICKY;
        try{
            Intent token=i.getParcelableExtra("token");
            if(token==null||!Settings.canDrawOverlays(this)){fail("请先开启悬浮窗并授权屏幕共享");return START_NOT_STICKY;}
            mode=i.getIntExtra("record",0);
            prefs=getSharedPreferences(Movie.PREFS,0);
            choice=prefs.getInt("seat",0);
            Calibration profile=prefs.getBoolean("learn",true)?Calibration.decode(prefs.getString(Calibration.KEY,"")):null;
            matchProfile=profile;
            if(profile!=null)watchProfile=Calibration.decode(prefs.getString(ViewMode.WATCH_KEY,""));
            scene=new Scene();
            if(prefs.getBoolean("autoPower",true)){
                Strength model=profile==null?new Strength():Strength.decode(prefs.getString(Strength.KEY,""));
                drive=new Drive(model,profile!=null);
            }
            if(mode!=0)recording="待录";
            startForeground(8,notification(),ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
            screenW=i.getIntExtra("width",0);screenH=i.getIntExtra("height",0);
            if(screenW<300||screenW>screenH){fail("请在竖屏模式启动");return START_NOT_STICKY;}
            w=Math.min(720,screenW)&~1;h=2*Math.round(w*screenH/(2f*screenW));
            pixels=new int[w*h];
            projection=getSystemService(MediaProjectionManager.class).getMediaProjection(Activity.RESULT_OK,token);
            projection.registerCallback(projectionCallback,ui);
            setupWindows();
            if(Build.VERSION.SDK_INT>=33)registerReceiver(lock,new IntentFilter(Intent.ACTION_SCREEN_OFF),RECEIVER_NOT_EXPORTED);
            else registerReceiver(lock,new IntentFilter(Intent.ACTION_SCREEN_OFF));
            receiverAdded=true;
            worker=new HandlerThread("cue-analysis");worker.start();frames=new Handler(worker.getLooper());
            if(mode!=0)recorder=new AutoRecorder(this,frames,mode,w,h,s->{
                if(ended||stopping)return;
                recording=s;label(current,alertNow);
            });
            reader=ImageReader.newInstance(w,h,PixelFormat.RGBA_8888,3);
            probeThread=new HandlerThread("cue-meter");probeThread.start();probe=new Handler(probeThread.getLooper());
            reader.setOnImageAvailableListener(this::process,probe);
            mirror=projection.createVirtualDisplay("CueGuide",w,h,getResources().getDisplayMetrics().densityDpi,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,reader.getSurface(),null,ui);
            if(mirror==null)throw new IllegalStateException();
            running=true;
        }catch(RuntimeException e){fail("启动失败，请检查悬浮窗和屏幕共享权限后重试（"+e.getClass().getSimpleName()+"）");}
        return START_NOT_STICKY;
    }
    private int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    private WindowManager.LayoutParams params(int width,int height,int extra){
        WindowManager.LayoutParams p=new WindowManager.LayoutParams(width,height,TYPE_APPLICATION_OVERLAY,
                FLAG_NOT_FOCUSABLE|FLAG_NOT_TOUCH_MODAL|FLAG_LAYOUT_IN_SCREEN|extra,PixelFormat.TRANSLUCENT);
        p.gravity=Gravity.TOP|Gravity.LEFT;
        p.setFitInsetsTypes(0);p.layoutInDisplayCutoutMode=LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
        return p;
    }
    private void setupWindows(){
        Display display=getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY);
        windowContext=createDisplayContext(display).createWindowContext(TYPE_APPLICATION_OVERLAY,null);
        wm=windowContext.getSystemService(WindowManager.class);
        layer=new Layer(windowContext);
        layer.setVisibility(View.INVISIBLE);
        WindowManager.LayoutParams p=params(-1,-1,FLAG_NOT_TOUCHABLE|FLAG_HARDWARE_ACCELERATED);
        p.alpha=.77f;
        if(Build.VERSION.SDK_INT>=31)p.alpha=Math.max(0,Math.min(.77f,getSystemService(InputManager.class).getMaximumObscuringOpacityForTouch()-.02f));
        p.setTitle("台球轨迹");wm.addView(layer,p);
        bar=new LinearLayout(windowContext);
        side=new TextView(windowContext);side.setTextSize(12);side.setGravity(Gravity.CENTER);
        side.setTextColor(0xffb7ffda);side.setTypeface(Typeface.DEFAULT_BOLD);
        side.setAutoSizeTextTypeUniformWithConfiguration(9,13,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        side.setPadding(dp(4),0,dp(4),0);
        bar.addView(side,new LinearLayout.LayoutParams(dp(78),-1));
        View divider=new View(windowContext);divider.setBackgroundColor(0x5e8ed5cf);
        LinearLayout.LayoutParams rule=new LinearLayout.LayoutParams(dp(1),dp(30));rule.gravity=Gravity.CENTER_VERTICAL;
        bar.addView(divider,rule);
        badge=new TextView(windowContext);
        badge.setTextSize(13);badge.setTypeface(Typeface.DEFAULT_BOLD);
        badge.setGravity(Gravity.CENTER);badge.setMaxLines(2);
        badge.setAutoSizeTextTypeUniformWithConfiguration(10,14,1,android.util.TypedValue.COMPLEX_UNIT_SP);
        badge.setPadding(dp(8),0,dp(8),0);
        GradientDrawable bg=new GradientDrawable();bg.setColor(0xef081c29);bg.setCornerRadius(dp(20));bg.setStroke(dp(1),0xcc4adaca);
        bar.setBackground(bg);bar.addView(badge,new LinearLayout.LayoutParams(0,-1,1));
        chip=params(Math.min(dp(282),screenW-dp(16)),dp(50),0);
        int safeTop=dp(28);
        try{
            int safe=wm.getCurrentWindowMetrics().getWindowInsets().getInsetsIgnoringVisibility(
                WindowInsets.Type.statusBars()|WindowInsets.Type.displayCutout()).top;
            if(safe>0)safeTop=safe;
        }catch(RuntimeException ignored){}
        final int topLimit=safeTop+dp(4);
        chip.x=(screenW-chip.width)/2;chip.y=topLimit;chip.setTitle("台球提示");
        label("等待球桌",false);
        bar.setOnClickListener(v->{
            if(drive!=null){
                Toast.makeText(this,displayMode==ViewMode.SPECTATOR?"观战只预览，力度未知":"左侧拉杆时自动读力，未拉杆显示预览",Toast.LENGTH_SHORT).show();return;
            }
            power=(power+1)%3;label("已切换力度",false);
            if(frames!=null)frames.post(()->{if(!ended&&latest!=null)present(latest,-1);});});
        bar.setOnTouchListener(new View.OnTouchListener(){
            float initX,initY;int left,top;boolean moved,held;
            final Runnable stop=()->{held=true;requestStop();};
            @Override public boolean onTouch(View v,MotionEvent e){
                switch(e.getActionMasked()){
                    case MotionEvent.ACTION_DOWN:
                        initX=e.getRawX();initY=e.getRawY();left=chip.x;top=chip.y;moved=false;held=false;
                        v.postDelayed(stop,750);return true;
                    case MotionEvent.ACTION_MOVE:
                        int dx=(int)(e.getRawX()-initX),dy=(int)(e.getRawY()-initY);
                        if(!moved && Math.hypot(dx,dy)>dp(7)){moved=true;v.removeCallbacks(stop);}
                        if(moved&&!ended){
                            chip.x=Math.max(0,Math.min(screenW-chip.width,left+dx));
                            chip.y=Math.max(topLimit,Math.min(screenH-chip.height-dp(36),top+dy));
                            try{wm.updateViewLayout(bar,chip);}catch(RuntimeException ignored){requestStop();}
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        v.removeCallbacks(stop);
                        if(!moved&&!held&&!stopping){
                            if(e.getX()<side.getWidth()){
                                if(displayMode!=ViewMode.PLAYER){
                                    Toast.makeText(GuideService.this,"对战视角可设置我方",Toast.LENGTH_SHORT).show();return true;
                                }
                                choice=(choice+1)%Teams.OPTIONS.length;
                                getSharedPreferences(Movie.PREFS,0).edit().putInt("seat",choice).apply();
                                showPrediction();
                            }else v.performClick();
                        }
                        return true;
                    case MotionEvent.ACTION_CANCEL:v.removeCallbacks(stop);return true;
                }
                return true;
            }
        });
        wm.addView(bar,chip);
    }
    private void label(String status,boolean alert){
        current=status;alertNow=alert;
        String seat=ViewMode.side(displayMode,shown,choice);
        String modeText=drive==null?Physics.POWER[power]+"力":forceLabel;
        String recordText=recording.isEmpty()?(drive==null?"  ·  轻点换档":""):"  ·  "+recording;
        String s=status+"\n"+modeText+recordText+learning;
        String key=s+seat+alert;
        if(key.equals(lastLabel))return;
        lastLabel=key;side.setText(seat);
        badge.setTextColor(alert||recording.equals("录制失败")?0xffffa28e:0xffa5fff2);badge.setText(s);
    }
    // Only this producer touches ImageReader. No full-frame conversion or physics here.
    private void process(ImageReader source){
        if(ended)return;
        try(Image frame=source.acquireLatestImage()){
            if(frame==null||ended)return;
            long ns=SystemClock.elapsedRealtimeNanos(),stamp=frame.getTimestamp();
            if(stamp>0&&imageBase==0){imageBase=stamp;clockBase=ns;}
            long ms=(stamp>0?clockBase+(stamp-imageBase):ns)/1000000L;
            Image.Plane plane=frame.getPlanes()[0];
            if(plane.getPixelStride()!=4)throw new IllegalStateException();
            int pitch=plane.getRowStride()/4;
            IntBuffer input=plane.getBuffer().order(ByteOrder.LITTLE_ENDIAN).asIntBuffer();
            Vision.Read board=liveBoard;
            int value=drive==null||board==null?0:Gauge.rgba(input,pitch,w,h,board.table);
            if(value==0&&hadBar)probeUntil=ns+800000000L;
            hadBar=value>0;
            boolean burst=!hadBar&&ns<probeUntil;
            long interval=burst?14000000L:hadBar?82000000L:targetNs;
            boolean analyze=ns-analysisNs>=interval;
            boolean highRate=(hadBar||burst||targetNs<20000000L)&&recorder!=null&&recorder.frameRate==60;
            boolean record=recorder!=null&&ns-captureNs>=(highRate?15000000L:30000000L);
            boolean full=!fullBusy&&(analyze||record);
            Vision.Dot quick=burst&&!(full&&analyze)?FastCue.find(input,pitch,w,h,liveAim):null;
            if(full){
                for(int y=0;y<h;y++){input.position(y*pitch);input.get(pixels,y*w,w);}
                fullBusy=true;
                if(analyze)analysisNs=ns;
                if(record)captureNs=ns;
            }
            // Positions and numbers only cross the thread boundary. Never retain an Image plane.
            if(full||value>0||burst||drive!=null&&ns-last>=82000000L){
                last=ns;
                if(!frames.post(()->consume(ns,ms,value,quick,full,analyze,record))&&full)fullBusy=false;
            }
            probeErrors=0;
        }catch(RuntimeException e){
            if(!ended&&++probeErrors==5)ui.post(()->fail("读取屏幕失败，请重新授权后启动"));
        }
    }
    // Single writer for all model state. The capture thread may still sample a new
    // meter value and a narrow cue strip while this thread is analysing a board.
    private void consume(long ns,long ms,int value,Vision.Dot quick,boolean full,boolean analyze,boolean record){
        try{
            if(ended)return;
            boolean redraw=false;
            if(drive!=null){
                int old=drive.percent();boolean held=drive.held();
                drive.meter(view==ViewMode.PLAYER?value:0,ms);
                redraw=old!=drive.percent()||held!=drive.held();
                if(!full||!analyze){
                    int before=drive.revision;drive.fast(quick,ms);
                    if(before!=drive.revision&&!ended)prefs.edit().putString(Strength.KEY,drive.model.encode()).apply();
                }
            }
            if(full){
                for(int j=0;j<pixels.length;j++){
                    int c=pixels[j];pixels[j]=0xff000000|((c&255)<<16)|(c&0xff00)|((c>>16)&255);
                }
                if(analyze){
                    latest=vision.analyze(pixels,w,h,coach!=null&&coach.watching()||drive!=null&&drive.tracking());
                    switchView(views.update(latest,ms));
                    liveBoard=latest;
                    if(latest.table==null)liveAim=null;
                    else if(latest.aim&&latest.quality>=.57)liveAim=latest;
                }
                if(record&&recorder.enabled())recorder.accept(analyze?latest.table:Vision.locate(pixels,w,h),pixels,ns);
            }
            if(full&&analyze){
                boolean moving=coach!=null&&coach.moving();
                present(latest,ms);
                if(!moving&&coach!=null&&coach.moving())fastUntil=ns+950000000L;
                targetNs=ns<fastUntil?14000000L:coach!=null&&coach.watching()?30000000L:82000000L;
                redrawTime=ns;
            }else if(redraw&&latest!=null&&(ns-redrawTime>=15000000L||value==0||value==100)){
                present(latest,-1);redrawTime=ns;
            }
            errorCount=0;
        }catch(RuntimeException ex){
            if(!ended&&++errorCount==5)ui.post(()->fail("无法分析屏幕，请重新启动辅助线"));
        }finally{if(full)fullBusy=false;}
    }
    private void present(Vision.Read r,long ms){
        int level=power;
        int oldRevision=drive==null?0:drive.revision;
        if(drive!=null&&ms>=0)r=drive.observe(r,ms);
        boolean learned=drive!=null&&oldRevision!=drive.revision;
        if(learned&&!ended)prefs.edit().putString(Strength.KEY,drive.model.encode()).apply();
        int viewed=view;
        double run=drive!=null&&viewed==ViewMode.PLAYER?drive.run():Strength.base(Drive.PREVIEW)/Strength.LOSS;
        Physics.Result result=drive==null?scene.update(r,level):scene.updateRun(r,run,true);
        String force=drive==null?"":viewed==ViewMode.SPECTATOR?"观战预览 "+Drive.PREVIEW+"%":drive.label();
        Vision.Read board=result==null?r:scene.board();
        boolean done=coach!=null&&ms>=0&&coach.accept(r,board,result,ms);
        if(done&&!ended)prefs.edit().putString(viewed==ViewMode.SPECTATOR?ViewMode.WATCH_KEY:Calibration.KEY,coach.profile.encode()).apply();
        String feedback=done?coach.profile.brief:null;
        int kept=coach==null?0:coach.profile.kept;
        boolean moving=coach!=null&&coach.moving();
        ui.post(()->{
            if(ended||stopping||level!=power)return;
            forceLabel=force;
            if(displayMode!=viewed){reviewUntil=0;learning="";displayMode=viewed;}
            if(kept>=0&&viewed!=ViewMode.UNKNOWN&&matchProfile!=null){
                learning="  ·  采样 "+kept;
                if(feedback!=null){review=feedback;reviewUntil=SystemClock.elapsedRealtime()+2000;}
                if(moving){review="跟踪走球";reviewUntil=SystemClock.elapsedRealtime()+450;}
            }
            shown=board;prediction=result;showPrediction();
        });
    }
    private void showPrediction(){
        if(shown==null){label("等待球桌",false);return;}
        int activeSeat=displayMode==ViewMode.PLAYER?choice:Teams.UNSET;
        Teams team=prediction==null?null:new Teams(shown,activeSeat,prediction);
        layer.show(shown.table,prediction,team,activeSeat);
        if(team==null)label(shown.table==null?"等待球桌":SystemClock.elapsedRealtime()<reviewUntil?review:shown.ghost==null?"等待瞄准":"瞄准点不清",false);
        else label(team.message,team.alert);
    }
    private void requestStop(){
        if(ended||stopping)return;
        stopping=true;
        if(recorder==null||frames==null){stopSelf();return;}
        ended=true;
        if(reader!=null)reader.setOnImageAvailableListener(null,null);
        if(projection!=null){projection.unregisterCallback(projectionCallback);projection.stop();projection=null;}
        if(badge!=null)badge.setText("正在保存录像");
        if(layer!=null)layer.setVisibility(View.INVISIBLE);
        frames.post(()->recorder.close(()->stopSelf()));
        ui.postDelayed(()->{if(running)stopSelf();},5500);
    }
    @Override public void onConfigurationChanged(Configuration c){
        super.onConfigurationChanged(c);
        if(c.orientation==Configuration.ORIENTATION_LANDSCAPE)fail("只支持竖屏，辅助线已停止");
    }
    @Override public void onDestroy(){
        ended=true;running=false;
        ui.removeCallbacksAndMessages(null);
        if(!stopping&&recorder!=null&&frames!=null)frames.post(()->recorder.close(()->{}));
        if(receiverAdded)unregisterReceiver(lock);
        if(reader!=null)reader.setOnImageAvailableListener(null,null);
        if(mirror!=null)mirror.release();
        if(projection!=null){projection.unregisterCallback(projectionCallback);projection.stop();}
        if(probe!=null&&reader!=null)probe.post(()->reader.close());
        else if(reader!=null)reader.close();
        if(probeThread!=null)probeThread.quitSafely();
        if(worker!=null)worker.quitSafely();
        if(wm!=null){
            try{if(bar!=null)wm.removeViewImmediate(bar);}catch(RuntimeException ignored){}
            try{if(layer!=null)wm.removeViewImmediate(layer);}catch(RuntimeException ignored){}
        }
        stopForeground(STOP_FOREGROUND_REMOVE);super.onDestroy();
    }
    final class Layer extends View{
        private final int[] origin=new int[2];
        private final Paint line=new Paint(Paint.ANTI_ALIAS_FLAG);
        private final DashPathEffect dashes=new DashPathEffect(new float[]{9,8},0);
        private Vision.Table table;
        private Physics.Result result;
        private Teams teams;
        private int seat=-1;
        private Canvas canvas;
        private final Path gap=new Path();
        Layer(Context ctx){super(ctx);line.setStyle(Paint.Style.STROKE);line.setStrokeCap(Paint.Cap.ROUND);}
        final Ink ink=new Ink(){
            protected void stroke(double x,double y,double a,double b,int color,float width,boolean dash){
                line.setColor(color);line.setStrokeWidth(width);line.setPathEffect(dash?dashes:null);
                canvas.drawLine((float)x,(float)y,(float)a,(float)b,line);
            }
            protected void circle(double x,double y,double r,int color,float width){
                line.setColor(color);line.setStrokeWidth(width);line.setPathEffect(null);
                canvas.drawCircle((float)x,(float)y,(float)r,line);
            }
        };
        void show(Vision.Table t,Physics.Result p,Teams next,int which){
            if(result==p&&table==t&&seat==which)return;
            teams=next;seat=which;
            table=t;result=p;
            setVisibility(result==null?View.INVISIBLE:View.VISIBLE);invalidate();
        }
        @Override protected void onDraw(Canvas c){
            if(table==null||result==null)return;
            canvas=c;getLocationOnScreen(origin);c.save();
            c.translate(-origin[0],-origin[1]);c.scale((float)screenW/w,(float)screenH/h);
            c.translate((float)table.x+.5f,(float)table.y+.5f);
            c.scale((float)table.sx,(float)table.sy);gap.rewind();
            gap.addCircle((float)result.gx,(float)result.gy,19f,Path.Direction.CW);
            c.clipOutPath(gap);ink.render(result,teams);c.restore();canvas=null;
        }
    }
}
