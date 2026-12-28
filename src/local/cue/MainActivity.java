package local.cue;

import android.app.*;
import android.content.*;
import android.content.pm.PackageManager;
import android.graphics.*;
import android.graphics.drawable.*;
import android.media.projection.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.view.*;
import android.widget.*;

public final class MainActivity extends Activity {
    private static final int INK=0xffebf8f8,MUTED=0xffacc5d1,ACCENT=0xff57e6cd,SURFACE=0xff122833;
    private static final int CAPTURE=3,NOTIFY=4;
    LinearLayout root;
    TextView overlay,start,hint,seat,saved,stats;
    Switch learn,autoPower;
    TextView speed;
    LinearLayout media;
    RadioButton[] modes=new RadioButton[3];
    SharedPreferences prefs;
    int mode;
    private final SharedPreferences.OnSharedPreferenceChangeListener watch=(p,k)->refresh();
    private final Runnable sync=new Runnable(){public void run(){
        refresh();if(GuideService.running)start.postDelayed(this,1000);
    }};
    private boolean asking;
    int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
    GradientDrawable bg(int color,int round){
        GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(round));return d;
    }
    void add(LinearLayout parent,View v,int margin){
        LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(-1,-2);
        p.topMargin=dp(margin);parent.addView(v,p);
    }
    TextView text(String s,int size,int color,boolean bold){
        TextView v=new TextView(this);v.setTextColor(color);v.setTextSize(size);v.setText(s);
        if(bold)v.setTypeface(Typeface.DEFAULT_BOLD);
        v.setLineSpacing(dp(2),1.07f);return v;
    }
    TextView button(String s,int color,int label,View.OnClickListener run){
        TextView v=text(s,16,label,true);
        v.setPadding(dp(10),dp(14),dp(10),dp(14));v.setGravity(Gravity.CENTER);
        v.setMinHeight(dp(52));
        v.setBackground(new RippleDrawable(android.content.res.ColorStateList.valueOf(0x44879fac),bg(color,15),null));
        v.setOnClickListener(run);v.setFocusable(true);return v;
    }
    @Override public void onCreate(Bundle b){
        super.onCreate(b);
        getWindow().setDecorFitsSystemWindows(false);
        ScrollView sc=new ScrollView(this);
        sc.setOnApplyWindowInsetsListener((v,i)->{
            Insets in=i.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());
            v.setPadding(in.left,in.top,in.right,in.bottom);return i;
        });
        root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(22),dp(18),dp(22),dp(28));sc.addView(root);
        prefs=getSharedPreferences(Movie.PREFS,0);
        mode=prefs.getInt("record",0);
        add(root,text("台球瞄线",30,INK,true),0);
        add(root,text("竖屏绿台    /    本机计算    /    试用版 1.4",13,ACCENT,true),4);
        Diagram diagram=new Diagram();
        root.addView(diagram,new LinearLayout.LayoutParams(-1,dp(114)));
        LinearLayout legend=new LinearLayout(this);
        String[] names={"白球","目标球","后续碰撞"};
        int[] colors={Ink.CUE,Ink.OBJ,Ink.NEXT};
        for(int i=0;i<3;i++){
            TextView l=text("━  "+names[i],14,colors[i],true);
            l.setGravity(Gravity.CENTER);
            legend.addView(l,new LinearLayout.LayoutParams(0,-2,1));
        }
        add(root,legend,0);
        seat=button("",SURFACE,INK,v->{
            new AlertDialog.Builder(this).setTitle("哪边是你？")
                .setSingleChoiceItems(Teams.OPTIONS,prefs.getInt("seat",0),(d,item)->{
                    prefs.edit().putInt("seat",item).apply();d.dismiss();refresh();
                }).show();
        });
        add(root,seat,16);
        add(root,text("对战时绿点是我方球，橙杠是对方球，金圈是黑八。观战显示左右球组，单独复盘。选左侧或右侧可按球号栏自动分组，也可直接指定全色或花色。",13,MUTED,false),8);
        LinearLayout clips=new LinearLayout(this);clips.setOrientation(LinearLayout.VERTICAL);
        clips.setPadding(dp(14),dp(12),dp(14),dp(12));clips.setBackground(bg(SURFACE,18));
        add(clips,text("自动录制",16,INK,true),0);
        RadioGroup choices=new RadioGroup(this);choices.setOrientation(LinearLayout.HORIZONTAL);
        String[] modesText={"关闭","全屏含力度条","仅球桌"};
        for(int j=0;j<3;j++){
            RadioButton m=new RadioButton(this);modes[j]=m;
            m.setId(301+j);m.setText(modesText[j]);m.setTextColor(INK);m.setTextSize(13);
            m.setPadding(0,0,0,0);
            choices.addView(m,new RadioGroup.LayoutParams(0,dp(45),j==1?1.65f:j==2?1.1f:1));
        }
        choices.check(301+mode);
        choices.setOnCheckedChangeListener((g,id)->{
            if(id>=301&&id<=303){mode=id-301;prefs.edit().putInt("record",mode).apply();refresh();}
        });add(clips,choices,0);
        add(clips,text("检测到球桌后录制无声 MP4，离桌自动保存，每 3 分钟分段。全屏也会录到聊天和通知，分享前请预览。",13,MUTED,false),2);
        add(root,clips,14);
        autoPower=new Switch(this);autoPower.setText("自动读取左侧力度条");autoPower.setTextColor(INK);
        autoPower.setTextSize(16);autoPower.setTypeface(Typeface.DEFAULT_BOLD);
        autoPower.setMinHeight(dp(48));autoPower.setPadding(dp(14),0,dp(14),0);
        autoPower.setBackground(bg(SURFACE,16));autoPower.setChecked(prefs.getBoolean("autoPower",true));
        autoPower.setOnCheckedChangeListener((v,enabled)->prefs.edit().putBoolean("autoPower",enabled).apply());
        add(root,autoPower,14);
        add(root,text("拉杆时显示实测条长并更新球路，未拉时按 78% 预览。右侧角度微调不计入力度。关闭自动读力可手选三档。",13,MUTED,false),7);
        overlay=button("允许显示在其他应用上层",0xff203b49,INK,v->{
            try{startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,Uri.parse("package:"+getPackageName())));}
            catch(Exception e){try{startActivity(new Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION));}
            catch(Exception ex){toast("请在系统设置中为台球瞄线打开悬浮窗权限");}}
        });
        add(root,overlay,12);
        start=button("启动辅助线",ACCENT,0xff082a30,v->{
            if(GuideService.running){
                startService(new Intent(this,GuideService.class).setAction("local.cue.STOP"));
                v.postDelayed(this::refresh,350);
                return;
            }
            if(!Settings.canDrawOverlays(this)){overlay.performClick();return;}
            if(asking)return;
            if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=PackageManager.PERMISSION_GRANTED
               &&!getPreferences(0).getBoolean("asked",false)){
                getPreferences(0).edit().putBoolean("asked",true).apply();
                requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},NOTIFY);
            }else capture();
        });
        add(root,start,12);
        hint=text("",13,MUTED,false);hint.setGravity(Gravity.CENTER);add(root,hint,10);
        LinearLayout training=new LinearLayout(this);training.setOrientation(LinearLayout.VERTICAL);
        training.setPadding(dp(14),dp(8),dp(14),dp(12));training.setBackground(bg(SURFACE,18));
        learn=new Switch(this);learn.setText("本机自动学习");learn.setTextSize(16);learn.setTextColor(INK);
        learn.setTypeface(Typeface.DEFAULT_BOLD);learn.setMinHeight(dp(44));
        learn.setChecked(prefs.getBoolean("learn",true));
        learn.setOnCheckedChangeListener((v,enabled)->prefs.edit().putBoolean("learn",enabled).apply());
        add(training,learn,0);
        speed=text("",14,ACCENT,false);add(training,speed,4);
        stats=text("",14,MUTED,false);add(training,stats,4);
        add(training,text("无需录像。只用左侧实拉后的白球直行段校准力度。连撞按球分段校准。新版使用重新拟合的曲线，不沿用旧修正。关掉学习后用初始参数，保留记录。",13,MUTED,false),8);
        add(training,button("查看力度学习",0xff203b49,INK,v->powerDetails()),10);
        add(training,button("对战复盘与校准参数",0xff203b49,INK,v->details()),10);
        add(training,button("观战学习记录",0xff203b49,INK,v->watchDetails()),8);
        add(root,training,14);
        saved=text("",13,MUTED,false);add(root,saved,12);
        media=new LinearLayout(this);
        media.addView(button("预览最近录像",SURFACE,ACCENT,v->openClip(false)),new LinearLayout.LayoutParams(0,-2,1));
        LinearLayout.LayoutParams gap=new LinearLayout.LayoutParams(0,-2,1);gap.leftMargin=dp(8);
        media.addView(button("分享最近录像",SURFACE,ACCENT,v->openClip(true)),gap);
        add(root,media,8);
        LinearLayout card=new LinearLayout(this);card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(17),dp(16),dp(17),dp(18));card.setBackground(bg(SURFACE,18));
        add(card,text("使用方法",16,INK,true),0);
        add(card,text("1    允许悬浮窗，启动后同意共享整个屏幕。",14,MUTED,false),10);
        add(card,text("2    切回 Soul，进入台球桌并瞄准。出现白圈时会自动画线。",14,MUTED,false),7);
        add(card,text("3    对战时点顶部悬浮条左侧切换我方，手动模式可点右侧换档。拖动移位，长按结束并保存。",14,MUTED,false),7);
        add(root,card,16);
        add(root,text("关闭录制时不保存画面。学习只保存本机校准数据和复盘摘要。无网络、麦克风或无障碍权限。共享期间其他应用画面也会进入内存，用完请停止。",13,MUTED,false),16);
        add(root,text("仅估算力度条比例，暂不计算旋转。分组、首碰和进袋提示仅供参考，不判定完整规则或胜负。",13,MUTED,false),8);
        setContentView(sc);
    }
    void refresh(){
        boolean on=GuideService.running,allowed=Settings.canDrawOverlays(this);
        overlay.setVisibility(allowed?View.GONE:View.VISIBLE);
        seat.setText("我方    "+Teams.OPTIONS[prefs.getInt("seat",0)]+"   ▾");
        seat.setEnabled(!on);
        learn.setEnabled(!on);autoPower.setEnabled(!on);
        speed.setText((!autoPower.isChecked()?"手动档 · 暂停力度学习\n":!learn.isChecked()?"暂停学习\n":"")+strength().summary());
        Calibration watch=Calibration.decode(prefs.getString(ViewMode.WATCH_KEY,""));
        stats.setText((learn.isChecked()?"":"已暂停    ")+"对战 · "+profile().summary()+"\n观战 · 已复盘 "+watch.shots+" 杆    可用 "+watch.kept+" 杆");
        for(RadioButton m:modes)m.setEnabled(!on);
        start.setText(on?(mode==0?"结束辅助线":"结束并保存录像"):mode==0?"启动辅助线":mode==1?"启动辅助线和全屏自动录制":"启动辅助线和球桌自动录制");
        String file=prefs.getString("name","");
        saved.setText(file.isEmpty()?"录像保存到 Movies/CueGuide":"最近保存    Movies/CueGuide/"+file);
        media.setVisibility(file.isEmpty()||on?View.GONE:View.VISIBLE);
        hint.setText(on?"运行中  ·  请切回球桌":!allowed?"需要悬浮窗权限":"悬浮窗已允许  ·  每次启动都需共享授权");
    }
    Calibration profile(){return Calibration.decode(prefs.getString(Calibration.KEY,""));}
    Strength strength(){return Strength.decode(prefs.getString(Strength.KEY,""));}
    void powerDetails(){
        AlertDialog.Builder box=new AlertDialog.Builder(this).setTitle("力度与起步速度")
            .setMessage(strength().detail()+"\n\n最近一次测速窗口统计拉杆至首段结束期间的处理帧率。相同球位不会重复计作新位置。"
                +(GuideService.running?"\n结束辅助线后可重置力度。":"")).setPositiveButton("完成",null);
        if(!GuideService.running)box.setNeutralButton("重置力度",(d,k)->{
            new AlertDialog.Builder(this).setTitle("恢复初始力度曲线？")
                .setMessage("清空手机新增的力度样本，保留内置曲线、角度复盘和录像。")
                .setNegativeButton("取消",null).setPositiveButton("确认重置",(v,w)->{
                    if(GuideService.running){toast("请先结束辅助线");return;}
                    prefs.edit().remove(Strength.KEY).apply();refresh();
                }).show();
        });
        box.show();
    }
    void watchDetails(){
        Calibration watch=Calibration.decode(prefs.getString(ViewMode.WATCH_KEY,""));
        AlertDialog.Builder box=new AlertDialog.Builder(this).setTitle("观战角度记录")
            .setMessage("观战与对战的角度分开学习。观战不采集力度，不标我方。\n\n"+watch.detail())
            .setPositiveButton("完成",null);
        if(!GuideService.running)box.setNeutralButton("重置观战",(d,k)->new AlertDialog.Builder(this)
            .setTitle("清除观战角度记录？").setNegativeButton("取消",null).setPositiveButton("确认重置",(v,j)->{
                if(!GuideService.running){prefs.edit().remove(ViewMode.WATCH_KEY).apply();refresh();}
            }).show());
        box.show();
    }
    void details(){
        AlertDialog.Builder box=new AlertDialog.Builder(this).setTitle("对战角度记录")
            .setMessage(profile().detail()+"\n\n首碰至少 4 杆，后续分段每类至少 6 杆。同杆同类取中位数。连续 3 段变差会撤销对应修正。"
                +(GuideService.running?"\n结束辅助线后可重置。":"")).setPositiveButton("完成",null);
        if(!GuideService.running)box.setNeutralButton("重置角度",(d,k)->{
            new AlertDialog.Builder(this).setTitle("恢复原始角度？")
                .setMessage("清空对战角度和复盘统计，保留观战学习、力度和录像。")
                .setNegativeButton("取消",null).setPositiveButton("确认重置",(v,w)->{
                    if(GuideService.running){toast("请先结束辅助线");return;}
                    prefs.edit().remove(Calibration.KEY).apply();refresh();
                }).show();
        });
        box.show();
    }
    void openClip(boolean share){
        String path=prefs.getString("uri",null);if(path==null)return;
        Uri uri=Uri.parse(path);
        try{
            try(android.os.ParcelFileDescriptor f=getContentResolver().openFileDescriptor(uri,"r")){
                if(f==null)throw new java.io.FileNotFoundException();
            }
            Intent a=new Intent(share?Intent.ACTION_SEND:Intent.ACTION_VIEW);
            if(share){
                a.setType("video/mp4");a.putExtra(Intent.EXTRA_STREAM,uri);
                a.setClipData(ClipData.newUri(getContentResolver(),"台球录像",uri));
            }else a.setDataAndType(uri,"video/mp4");
            a.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(share?Intent.createChooser(a,"分享最近录像"):a);
        }catch(Exception ex){toast("无法打开，请在相册或 Movies/CueGuide 中查找录像");}
    }
    @Override protected void onResume(){
        super.onResume();prefs.registerOnSharedPreferenceChangeListener(watch);
        start.removeCallbacks(sync);sync.run();
    }
    @Override protected void onPause(){
        prefs.unregisterOnSharedPreferenceChangeListener(watch);start.removeCallbacks(sync);super.onPause();
    }
    @Override public void onRequestPermissionsResult(int code,String[] names,int[] results){
        super.onRequestPermissionsResult(code,names,results);if(code==NOTIFY)capture();
    }
    void toast(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
    void capture(){
        try{
            MediaProjectionManager m=getSystemService(MediaProjectionManager.class);
            Intent i=Build.VERSION.SDK_INT>=34?m.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay()):m.createScreenCaptureIntent();
            asking=true;startActivityForResult(i,CAPTURE);
        }catch(Exception e){asking=false;toast("无法发起屏幕共享，请检查系统录屏限制");}
    }
    @Override protected void onActivityResult(int code,int result,Intent data){
        super.onActivityResult(code,result,data);
        if(code!=CAPTURE)return;
        asking=false;
        if(result!=RESULT_OK||data==null){toast("未共享屏幕，辅助线未启动");return;}
        try{
            Intent s=new Intent(this,GuideService.class).putExtra("token",data);
            Rect screen=getSystemService(WindowManager.class).getMaximumWindowMetrics().getBounds();
            s.putExtra("record",mode).putExtra("width",screen.width()).putExtra("height",screen.height());
            startForegroundService(s);
            start.removeCallbacks(sync);start.postDelayed(sync,350);
        }catch(Exception e){toast("启动失败，请检查屏幕共享和悬浮窗权限");}
    }

    /** Static legend. It never triggers the live green-table detector. */
    final class Diagram extends View {
        Diagram(){super(MainActivity.this);setContentDescription("示意图，白球碰库后击打目标球，接力球沿虚线进入右侧袋");}
        void route(Canvas c,Paint p,int color,float x,float y,float u,float v,boolean dash){
            p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(2.4f);p.setColor(color);
            if(dash)p.setPathEffect(new DashPathEffect(new float[]{5,5},0));
            c.drawLine(x,y,u,v,p);p.setPathEffect(null);
            float a=(float)Math.atan2(v-y,u-x),m=(x+u)/2,n=(y+v)/2;
            for(float b:new float[]{a-.56f,a+.56f})c.drawLine(m,n,m-6*(float)Math.cos(b),n-6*(float)Math.sin(b),p);
        }
        void ball(Canvas c,Paint p,int color,int x,int y){
            p.setStyle(Paint.Style.FILL);p.setColor(color);c.drawCircle(x,y,8,p);
            p.setColor(0x99ffffff);c.drawCircle(x-2.5f,y-2.5f,2,p);
        }
        @Override protected void onDraw(Canvas c){
            super.onDraw(c);
            Paint p=new Paint(3);p.setStrokeCap(Paint.Cap.ROUND);
            float s=Math.min(getWidth()/320f,getHeight()/132f);c.translate(getWidth()/2f-160*s,getHeight()/2f-66*s);c.scale(s,s);
            p.setColor(0xff14434a);c.drawRoundRect(1,10,319,122,15,15,p);
            p.setColor(0xff28636a);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(2);c.drawRoundRect(10,19,310,113,9,9,p);
            for(float x:new float[]{12,160,308})for(float y:new float[]{21,111}){
                p.setStyle(Paint.Style.FILL);p.setColor(0xff061e29);c.drawCircle(x,y,8,p);
            }
            route(c,p,Ink.CUE,44,92,106,27,false);route(c,p,Ink.CUE,106,27,160,83,false);
            route(c,p,Ink.OBJ,172,80,224,55,false);route(c,p,Ink.NEXT,235,52,303,23,true);
            ball(c,p,INK,44,92);ball(c,p,0xfff4ad35,167,85);ball(c,p,0xffc96ddb,232,52);
            p.setColor(ACCENT);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(2.5f);c.drawCircle(308,21,10,p);
        }
    }
}
