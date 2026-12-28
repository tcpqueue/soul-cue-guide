package local.cue;
import java.util.*;
public class Trace {
 public static void main(String[] args)throws Exception{
  Locale.setDefault(Locale.ROOT);
  for(String arg:args){
   int n=Integer.parseInt(arg);
   Vision.Read r=Replay.inspect(Replay.load(n));
   Physics.Result p=Physics.solve(r,1);
   if(p==null){System.out.println(n+" ---");continue;}
   System.out.printf("%3d %s %s %d/%d agree%d ",n,p.kind(),p.verdict(),p.contacts,p.banks,p.agreement);
   for(Physics.Segment b:p.lines)System.out.printf("%s%.0f,%.0f→%.0f,%.0f%c ",b.id==r.cue?"W":String.valueOf(b.id)+":",r.table.x+b.x,r.table.y+b.y,r.table.x+b.ex,r.table.y+b.ey,"-#*o".charAt(b.event));
   System.out.println();
  }
 }
}
