package local.cue;

import java.awt.*;
import java.awt.image.BufferedImage;
import static java.lang.Math.*;
import java.util.Locale;
public final class Checks {
    static int count;
    static void check(boolean ok,String message){
        if(!ok)throw new AssertionError(message);
        count++;
    }
    static Vision.Read test(boolean rail,boolean second){
        Vision.Read r=new Vision.Read();
        r.table=new Vision.Table(0,0,1,1);r.quality=1;r.aim=true;
        r.balls.add(new Vision.Dot(100,406));r.cue=0;
        r.balls.add(new Vision.Dot(240,406));
        if(second)r.balls.add(new Vision.Dot(320,406));
        r.normal=0;
        if(rail){
            r.angle=PI;r.ghost=new Vision.Dot(18,406);
        }else{
            r.angle=0;r.target=1;r.ghost=new Vision.Dot(240-Physics.D,406);
        }
        return r;
    }
    public static void main(String[] args)throws Exception{
        Locale.setDefault(Locale.ROOT);
        Physics.Result p=Physics.solve(test(false,false),1);
        check(p.contacts==1&&p.pocket==3&&p.ball==1&&p.scratch==-1,"direct pot");
        p=Physics.solve(test(false,true),1);
        check(p.contacts==2&&p.pocket==3&&p.ball==2,"combination");
        Vision.Read r=test(true,false);
        r.balls.clear();
        r.balls.add(new Vision.Dot(100,290));r.ghost=new Vision.Dot(18.15,320);
        r.angle=atan2(30,-81.85);
        r.balls.add(new Vision.Dot(200,320+(200-18.15)*30/81.85));
        p=Physics.solve(r,1);
        check(p.kick&&p.banks>0&&p.contacts>=1&&p.first==1,"kick");
        Vision.Read scratch=test(true,false);scratch.balls.remove(1);scratch.ghost=new Vision.Dot(9,406);
        check(Physics.solve(scratch,1).scratch==2,"cue ball warning");
        Vision.Read distant=test(false,false);
        distant.balls.get(0).x=60;distant.balls.get(0).y=50;
        distant.balls.get(1).x=300;distant.balls.get(1).y=760;
        distant.ghost=new Vision.Dot(300-Physics.D,760);
        distant.angle=atan2(710,240-Physics.D);
        Physics.Result light=Physics.solve(distant,0),heavy=Physics.solve(distant,2);
        check(light!=null&&heavy!=null&&light.banks<heavy.banks,"power changes extent");
        Scene scene=new Scene();
        r=test(false,false);p=scene.update(r,1);
        check(scene.update(test(false,false),1)==p,"stationary lock");
        check(scene.update(r,2)!=p,"force change");
        check(scene.update(new Vision.Read(),1)==null&&scene.table()==null,"clear on loss");
        check(new Vision().analyze(new int[720*1600],720,1600).table==null,"black frame");
        if(args.length>0){
          int[][] shots={{0,3},{49,2},{74,3},{101,2},{200,2},{208,2},{217,0},{345,3},{359,3},{368,1}};
          for(int[] shot:shots){
            BufferedImage im=Replay.load(shot[0]);Vision.Read q=Replay.inspect(im);
            p=Physics.solve(q,1);
            check(p!=null&&p.pocket==shot[1],"pocket at "+shot[0]);
            if(shot[0]==49||shot[0]==200||shot[0]==359)check(p.kick&&p.first>=0,"rail at "+shot[0]);
            if(shot[0]==49||shot[0]==101)check(p.contacts>=2,"multiple contacts "+shot[0]);
            if(shot[0]==0||shot[0]==345||shot[0]==359){
              for(double scale:new double[]{.85,1.0,1.15}){
                BufferedImage tmp=new BufferedImage(720,1600,BufferedImage.TYPE_INT_ARGB);
                Graphics2D g=tmp.createGraphics();
                g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR);
                g.translate(360,836);g.scale(scale,scale);g.translate(-360,-800);g.drawImage(im,0,0,null);g.dispose();
                Vision.Read scaled=Replay.inspect(tmp);
                check(scaled.aim&&Physics.solve(scaled,1)!=null,"shifted table "+shot[0]+" scale "+scale);
              }
            }
          }
          for(int i:new int[]{2,4,31,222,230,232,236})check(Physics.solve(Replay.inspect(Replay.load(i)),1)==null,"no line "+i);
        }
        System.out.println("Passed "+count+" checks.");
    }
}
