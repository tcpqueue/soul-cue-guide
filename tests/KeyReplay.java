package local.cue;
import java.io.*;
import java.util.*;
import java.nio.*;
import java.nio.file.*;
import static java.lang.Math.*;

/** Compares full and narrow path sampling using the same original frame times. */
public final class KeyReplay {
    public static void main(String[] args)throws Exception{
        Locale.setDefault(Locale.ROOT);
        File[] files=new File(args[1]).listFiles(x->x.getName().endsWith(".mp4"));Arrays.sort(files);
        File samples=new File(args[3]);int k=0;
        Strength[] models={new Strength(),new Strength(),new Strength()};int active=0;
        double lastEnd=-1;int lastFile=-1;
        for(String line:Files.readAllLines(Paths.get(args[2]))){
            String[] f=line.trim().split("\\s+");int i=Integer.parseInt(f[0]);double start=max(0,Double.parseDouble(f[1])-.68);
            File sample=new File(samples,String.format("%02d_%02d.dat",++k,i));
            // Two coloured stretches of the same cancelled pull share a replay window.
            if(i==lastFile&&start<lastEnd)continue;
            lastFile=i;lastEnd=Double.parseDouble(f[2]);
            List<DriveReplay.Sample> frames=DriveReplay.samples(sample);
            String from=String.format("%.3f",start);
            Process p=new ProcessBuilder(args[0],"-hide_banner","-loglevel","error","-threads","2","-ss",from,"-i",files[i].getAbsolutePath(),"-t","3.2","-an","-fps_mode","passthrough","-enc_time_base","1:90000","-pix_fmt","rgba","-f","rawvideo","-").redirectError(ProcessBuilder.Redirect.INHERIT).start();
            byte[] data=new byte[720*1600*4];
            IntBuffer raw=ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).asIntBuffer();
            Drive[] d={new Drive(models[0],true),new Drive(models[1],true),new Drive(models[2],true)};
            int[] before={models[0].kept,models[1].kept,models[2].kept};
            long[] next=new long[3];
            Vision.Read aim=null;int green=0,idx=0;
            try(InputStream in=p.getInputStream()){
                while(in.readNBytes(data,0,data.length)==data.length){
                    DriveReplay.Sample b=frames.get(idx++);
                    int meter=Gauge.rgba(raw,720,720,1600,b.r.table);
                    if(meter!=b.pct)throw new AssertionError("buffer disagrees with strip "+k+" "+b.ms+" "+meter+" "+b.pct);
                    if(meter>0)green++;
                    if(b.r.aim&&b.r.quality>.57)aim=b.r;
                    Vision.Dot dot=FastCue.find(raw,720,720,1600,aim);
                    for(int h=0;h<3;h++){
                        Drive shot=d[h];shot.meter(meter,b.ms);
                        if(h==0||b.ms>=next[h]){
                            shot.observe(b.r,b.ms);next[h]=b.ms+(shot.pulling()?82:80);
                        }else if(h==2)shot.fast(dot,b.ms);
                    }
                }
            }
            if(p.waitFor()!=0)throw new IOException("ffmpeg");
            if(green>0)active++;
            System.out.print(sample.getName()+" active="+green);
            for(int j=0;j<3;j++)System.out.print(" "+(models[j].kept-before[j]));
            System.out.println("   "+(before[2]<models[2].kept?models[2].recent:""));
        }
        System.out.println("windows="+active+" full="+models[0].kept+" slow="+models[1].kept+" with fast lane="+models[2].kept);
    }
}
