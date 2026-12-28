package local.cue;
import java.util.*;
public class Track {
 public static void main(String[] a)throws Exception{
  Locale.setDefault(Locale.ROOT);
  Vision v=Replay.vision;
  for(String arg:a){
   int n=Integer.parseInt(arg);Vision.Read r=Replay.inspect(Replay.load(n));
   if(r.table==null)continue;
   if(r.ghost==null)v.balls(r);
   System.out.printf("%d ",n);
   for(Vision.Dot d:r.balls)System.out.printf("%.0f,%.0f%s ",d.x+r.table.x,d.y+r.table.y,d.white>.9?"w":"");
   System.out.println();
  }
 }
}
