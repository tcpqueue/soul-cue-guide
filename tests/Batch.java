package local.cue;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.*;
public class Batch{
 public static void main(String[] args)throws Exception{
  Locale.setDefault(Locale.ROOT);
  int n=0,t=0,g=0,aim=0,solved=0,repeat=0,stable=0,fail=0,begin=0,roll=0,finish=0,recorded=0,groups=0;
  CapturePlan plan=new CapturePlan(CapturePlan.FULL,720,1600);
  for(int i=0;i<Integer.parseInt(args[0]);i++){
    BufferedImage b=Replay.load(i);
    Vision.Read r=Replay.inspect(b);n++;
    if(r.table!=null)t++;
    int act=plan.step(r.table,1000L*i);
    if(act==CapturePlan.BEGIN)begin++;
    if(act==CapturePlan.ROLL)roll++;
    if(act==CapturePlan.FINISH)finish++;
    if(act==CapturePlan.WRITE||act==CapturePlan.BEGIN||act==CapturePlan.ROLL){
       recorded++;
       if(i>=222&&i<=236)throw new AssertionError("lobby recorded");
    }
    if(r.ghost!=null)g++;
    if(r.aim)aim++;
    Scene session=new Scene();Physics.Result p=session.update(r,1);
    if(p==null){if(r.ghost!=null)System.out.printf("incomplete %03d %s%n",i,r.aim);continue;}
    solved++;
    Teams team=new Teams(r,Teams.LEFT,p);
    if(team.group!=Teams.NONE)groups++;
    Vision.Read feed=Replay.inspect(Render.paint(b,r,p,team));
    Physics.Result q=session.update(feed,1);
    if(q==null)System.out.println("lost "+i);
    else{
     repeat++;
     if(q.pocket==p.pocket&&q.scratch==p.scratch)stable++;
     else System.out.printf("change %d p%d s%d -> p%d s%d%n",i,p.pocket,p.scratch,q.pocket,q.scratch);
    }
    if(i>=222&&i<=236)fail++;
    for(Physics.Segment s:p.lines)if(!Double.isFinite(s.x+s.y+s.ex+s.ey)||s.ex< -34||s.ey< -34||s.ex>436||s.ey>846)throw new AssertionError();
  }
  if(plan.reset())finish++;
  System.out.printf("recorded samples=%d starts=%d splits=%d closes=%d groups=%d%n",recorded,begin,roll,finish,groups);
  if(begin!=2||roll!=1||finish!=2)throw new AssertionError("clip events");
  System.out.printf("frames=%d table=%d ghost=%d aim=%d solved=%d repeat=%d stable=%d lobbyPrediction=%d%n",n,t,g,aim,solved,repeat,stable,fail);
 }
}
