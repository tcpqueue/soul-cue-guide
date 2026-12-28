package local.cue;
import java.io.*;
import java.util.*;
import static java.lang.Math.*;
public final class BarScan {
    public static void main(String[] args)throws Exception{
        Locale.setDefault(Locale.ROOT);
        File[] files=new File(args[1]).listFiles(x->x.getName().endsWith(".mp4"));Arrays.sort(files);
        for(int i=0;i<files.length;i++){
            Process ff=new ProcessBuilder(args[0],"-threads","2","-v","error","-i",files[i].getAbsolutePath(),"-an","-vf","fps=25:start_time=0:round=up,crop=48:308:46:828","-pix_fmt","rgb24","-f","rawvideo","-").redirectError(ProcessBuilder.Redirect.INHERIT).start();
            byte[] data=new byte[48*308*3];int n=0,first=-1,last=-1;
            StringBuilder readings=new StringBuilder();
            try(InputStream input=ff.getInputStream()){
                while(input.readNBytes(data,0,data.length)==data.length){
                    int low=1600,high=0,bright=0;
                    for(int y=12;y<292;y++){
                        int width=0;
                        for(int x=14;x<=32;x++){
                            int pos=3*(y*48+x);
                            int r=data[pos]&255,g=data[pos+1]&255,b=data[pos+2]&255;
                            if(max(r,g)>168&&max(r,g)-b>78&&r>69)width++;
                        }
                        if(width>=10){low=min(low,y+828);high=max(high,y+828);bright++;}
                    }
                    if(low<864&&bright>10){
                        if(first<0)first=n;last=n;readings.append(high).append(' ');
                    }
                    if(last>=0&&n-last>2){
                        System.out.printf("%02d  %6.2f %6.2f   %s%n",i,first/25.,last/25.,readings);
                        first=last=-1;readings.setLength(0);
                    }
                    n++;
                }
            }
            if(last>=0)System.out.printf("%02d  %6.2f %6.2f   %s%n",i,first/25.,last/25.,readings);
            if(ff.waitFor()!=0)throw new IOException("ffmpeg failed");
        }
    }
}
