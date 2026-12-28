package local.cue;
import java.nio.*;
import java.util.*;
import java.io.*;
import static java.lang.Math.*;

public final class DriveReplay {
    static class Sample{
        int pct;Vision.Read r;long ms;
        Sample(DataInputStream in,int[] pixels,byte[] strip)throws IOException{
            ms=in.readLong();r=Sequence.read(in);
            in.readFully(strip);
            IntBuffer buf=ByteBuffer.wrap(strip).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer();
            for(int y=826;y<1134;y++)buf.get(pixels,720*y+46,48);
            pct=Gauge.read(pixels,720,1600,r.table);
        }
    }
    static List<Sample> samples(File f)throws IOException{
        List<Sample> a=new ArrayList<>();int[] pixels=new int[720*1600];byte[] strip=new byte[308*48*4];
        try(DataInputStream in=new DataInputStream(new BufferedInputStream(new FileInputStream(f)))){
            try{while(true)a.add(new Sample(in,pixels,strip));}catch(EOFException end){}
        }
        return a;
    }
    public static void main(String[] args)throws Exception{
        Locale.setDefault(Locale.ROOT);
        File[] all=new File(args[0]).listFiles(x->x.getName().endsWith(".dat"));Arrays.sort(all);
        Strength profile=new Strength();int pulls=0,seen=0;
        long end=-1;String prev="";
        for(File file:all){
            if(file.length()==0||args.length>=2&&!file.getName().matches("("+args[1]+")_.+"))continue;
            List<Sample> frames=samples(file);
            // Do not recount adjacent windows of a single cancelled pull.
            if(args.length==1){
                String clip=file.getName().substring(3);
                if(prev.equals(clip)&&!frames.isEmpty()&&frames.get(0).ms<end)continue;
                prev=clip;end=frames.get(frames.size()-1).ms-4000;
                Drive drive=new Drive(profile,true);int before=profile.shots;
                int maxPct=0;
                for(Sample f:frames){
                    drive.meter(f.pct,f.ms);drive.observe(f.r,f.ms);maxPct=max(maxPct,f.pct);
                }
                if(profile.shots>before||maxPct>0)pulls++;
                if(profile.shots>before)seen++;
                System.out.printf("%s %3d%%  %s%n",file.getName(),maxPct,profile.shots>before?profile.recent:"no fit");
                continue;
            }
            int n=0,m=0,idx=-1; Vision.Read board=null;String seq="";
            for(int i=0;i<frames.size();i++){
                Sample f=frames.get(i);
                if(f.pct>0){idx=i;seq+=f.pct+" ";n++;if(f.r.aim)m++;}
            }
            System.out.print(file.getName()+" "+m+"/"+n+"% "+seq);
            if(idx<0){System.out.println();continue;}
            for(int i=idx;i>=0;i--)if(frames.get(i).r.aim){board=frames.get(i).r;break;}
            if(board==null){System.out.println(" no aim");continue;}
            Vision.Dot cue=board.balls.get(board.cue);
            System.out.printf("  L%.0f Q%.2f t%.2f ",cue.dist(board.ghost),board.quality,frames.get(idx).ms/1000.);
            for(int j=idx+1;j<min(idx+16,frames.size());j++){
                Sample b=frames.get(j);Vision.Dot d=null;
                for(Vision.Dot v:b.r.balls)if(Coach.white(v))d=v;
                if(d==null){System.out.print(" -");continue;}
                double dx=d.x-cue.x,dy=d.y-cue.y;
                System.out.printf(" %d:%.0f/%.0f",b.ms-frames.get(idx).ms,dx*cos(board.angle)+dy*sin(board.angle),dy*cos(board.angle)-dx*sin(board.angle));
            }
            System.out.println();
        }
        if(args.length==1)System.out.println("windows="+pulls+" measured="+seen+" valid="+profile.kept+"\n"+profile.detail());
    }
}
