package local.cue;
import java.io.*;
import java.util.*;
public class LearnReplay {
 public static void main(String[] args)throws Exception{
    Locale.setDefault(Locale.ROOT);
    Calibration c=new Calibration();Scene scene=new Scene(c);Coach coach=new Coach(c);
    int n=0;long last=-1000;int step=args.length>=2?Integer.parseInt(args[1]):1;
    double[] origin=new double[3],actual=new double[3];int[] counts=new int[3];int changed=0;
    try(DataInputStream in=new DataInputStream(new BufferedInputStream(new FileInputStream(args[0])))){
        while(true){
            Vision.Read r=Sequence.read(in);
            long ms=(long)n++*40;
            if(n%step!=0)continue;
            if(ms-last<(coach.watching()?33:82))continue;
            last=ms;
            Physics.Result p=scene.update(r,1);
            if(coach.accept(r,scene.board(),p,ms)){
                System.out.printf("%6.2fs #%02d  %s",ms/1000.,c.shots,c.recent);
                for(Calibration.Reading x:coach.last){
                    counts[x.type]++;origin[x.type]+=Math.abs(x.raw);actual[x.type]+=Math.abs(x.raw-x.applied);
                    if(x.applied!=0)changed++;
                    System.out.printf(" [%d: %.3f / used %.3f  %dpts %.1fpx]",x.type,x.raw,x.applied,x.points,x.travel);
                }
                System.out.println();
            }
        }
    }catch(EOFException e){}
    for(int i=0;i<3;i++)System.out.printf("%s n=%d baseline %.3f compared %.3f%n",Calibration.LABEL[i],counts[i],origin[i]/Math.max(1,counts[i]),actual[i]/Math.max(1,counts[i]));
    System.out.printf("frames=%d altered=%d%n",n,changed);
    System.out.println(c.detail());
 }
}
