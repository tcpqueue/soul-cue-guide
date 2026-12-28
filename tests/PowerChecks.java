package local.cue;

import java.nio.IntBuffer;
import java.util.*;
import static java.lang.Math.*;

public final class PowerChecks {
    static int count;
    static void ok(boolean yes,String detail){
        if(!yes)throw new AssertionError(detail);count++;
    }
    static final Vision.Table table=new Vision.Table(158,365,1,1);
    static int[] picture(int level,boolean right){
        int[] p=new int[720*1600];Arrays.fill(p,0xff288035);
        for(int y=850;y<=842+(int)round(269*level/100.);y++)for(int i=-10;i<=10;i++)
            p[720*y+(right?652:69)+i]=y<890?0xff8dee30:y<981?0xffffba24:0xfff05120;
        return p;
    }
    static Vision.Read aim(){
        Vision.Read r=new Vision.Read();r.aim=true;r.quality=.92;r.table=table;r.cue=0;
        r.balls.add(CoachChecks.ball(151,95,true));r.balls.add(CoachChecks.ball(180,580,false));
        r.angle=PI/2;r.normal=atan2(sqrt(Physics.D*Physics.D-29*29),29);
        r.ghost=new Vision.Dot(151,580-Physics.D*sin(r.normal));r.target=1;
        return r;
    }
    static Vision.Read moving(double dist){
        Vision.Read r=new Vision.Read();r.table=table;
        r.balls.add(CoachChecks.ball(151,95+dist,true));r.balls.add(CoachChecks.ball(180,580,false));return r;
    }
    static void train(Drive d,int pct,double speed,long start,int fps,boolean narrow){
        int step=1000/fps;
        for(int dt=-250;dt<0;dt+=step){
            long t=start+dt;
            d.meter(dt<-120?0:dt<-70?100:pct,t);
            d.observe(aim(),t);
        }
        for(int dt=0;dt<=900;dt+=step){
            int n=max(0,(int)floor((dt-72)*.06));
            double pos=speed*(1-pow(1-Strength.LOSS,n))/Strength.LOSS;
            d.meter(0,start+dt);
            if(narrow&&dt%96!=0)d.fast(pos<8?null:CoachChecks.ball(151,95+pos,true),start+dt);
            else d.observe(moving(pos),start+dt);
        }
    }
    public static void main(String[] args){
        int[] p=picture(78,false);
        ok(Gauge.read(p,720,1600,table)==78,"78 percent");
        ok(Gauge.read(picture(100,false),720,1600,table)==100,"saturated");
        ok(wrongLayout(p),"wrong layout");
        ok(Gauge.read(picture(100,true),720,1600,table)==0,"ignore right angle control");
        int[] red=new int[p.length];Arrays.fill(red,0xfffc331c);
        ok(Gauge.read(red,720,1600,table)==0,"uniform red");
        IntBuffer padded=IntBuffer.allocate(752*1600);
        for(int y=0;y<1600;y++)for(int x=0;x<720;x++){
            int c=p[720*y+x];padded.put(752*y+x,0xff000000|((c&255)<<16)|(c&0xff00)|((c>>16)&255));
        }
        ok(Gauge.rgba(padded,752,720,1600,table)==78,"padded RGBA rows");
        for(int j=-16;j<=16;j++)for(int i=-16;i<=16;i++)if(j*j+i*i<=256)
            padded.put((365+250+j)*752+158+151+i,0xffd6d8d8);
        Vision.Dot cue=FastCue.find(padded,752,720,1600,aim());
        ok(cue!=null&&abs(cue.y-250)<.1,"narrow tracker");
        ok(FastCue.find(IntBuffer.wrap(p),720,720,1600,aim())==null,"empty corridor");
        Scene sc=new Scene();Vision.Read r=aim();
        Physics.Result normal=sc.updateRun(r,1395,true),low=sc.updateRun(r,290,true);
        ok(low!=normal&&low.shortfall&&low.pocket==-1&&low.first==-1,"early stop");
        ok(new Teams(r,Teams.LEFT,low).message.contains("不足"),"short warning");
        ok(sc.updateRun(r,290,true)==low,"same power reuses scene");
        ok(sc.updateRun(r,1395,true).first==1,"changing power recomputes");
        ok(sc.updateRun(r,Double.NaN,true)==null,"invalid distance");
        ok(sc.updateRun(r,0,true)==null,"zero distance");
        Strength model=new Strength();
        ok(abs(model.speed(100)/Strength.LOSS-1398)<1.0,"initial range");
        Drive d=new Drive(model,true);d.meter(0,100);d.observe(r,100);
        ok(!d.held()&&d.label().contains("预览"),"preview");
        d.meter(95,180);d.meter(39,240);
        ok(d.percent()==39,"use last reading even when decreasing");
        d.meter(0,280);ok(d.held(),"release is latched");
        for(int i=1;i<22;i++){d.meter(0,280+i*32);d.observe(r,280+i*32);}
        ok(!d.held()&&model.shots==0,"cancel without movement");
        for(int i=0;i<30;i++){d.meter(0,1000+i*40);d.observe(moving(i*10),1000+i*40);}
        ok(model.kept==0,"no training on opponent or preview");
        d.meter(80,2400);d.meter(80,2450);d.meter(0,3100);
        ok(!d.tracking(),"stale bar");
        Drive.Track duplicates=new Drive.Track(aim(),40,100);
        duplicates.add(17,133);duplicates.add(17,141);duplicates.add(17.45,149);
        ok(duplicates.n==1,"duplicate frames count once");
        for(int hz:new int[]{30,60,120}){
            Strength f=new Strength();
            for(int i=0;i<10;i++)train(new Drive(f,true),40,13.80,2000+2000*i,hz,i%2==0);
            ok(f.kept==10&&f.count[2]==10,"speed samples at "+hz);
            ok(abs(f.speed(40)-13.8)<.19&&f.updates>=1,"learned 40% velocity at "+hz);
            ok(abs(f.speed(78)-Strength.PARTIAL)<1e-6&&abs(f.speed(100)-Strength.FULL)<1e-6,"do not transfer to full power");
            ok(f.error<f.rawError,"improved on held-back synthetic shots");
            ok(f.lastHz>hz*.87&&f.lastHz<hz*1.15,"measured sampling rate");
            ok(f.lastPoints>3&&f.lastPoints<=32,"bounded position buffer");
            ok(Strength.decode(f.encode()).encode().equals(f.encode()),"restore model");
        }
        Strength bad=new Strength();
        bad.finish(40,Double.NaN);bad.finish(120,22);bad.finish(50,0);
        ok(bad.kept==0&&bad.updates==0,"reject outliers");
        ok(Strength.decode("nope").shots==0,"bad state reset");
        train(new Drive(bad,false),78,25.1,2000,60,true);
        ok(bad.kept==0,"learning disabled");
        for(int i=0;i<80;i++)bad.finish(90,34);
        ok(bad.at(5)<bad.at(6)&&bad.used[5]==13,"ordered curve and bounded history");
        for(int i=1;i<=100;i++)if(bad.speed(i)<=bad.speed(i-1))throw new AssertionError("non-increasing response");
        ok(Strength.decode(bad.encode()).kept==80,"ring buffer restart");
        System.out.println("PowerChecks passed: "+count);
    }
    static boolean wrongLayout(int[] p){
        return Gauge.read(p,720,1600,null)==0&&Gauge.read(p,720,1600,new Vision.Table(20,365,1,1))==0;
    }
}
