import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.Socket;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

public class StressTest {
    public static void main(String[] args) throws InterruptedException{
        //100 kişilik bir saldırı timi
        ExecutorService saldiriTimi = Executors.newFixedThreadPool(100);
        int toplamIstek = 100;
        long startTime = System.currentTimeMillis();

        System.out.println("Saldiri basliyor: "+ (toplamIstek * 100) +" adet INCR komutu atilacak.");

        for (int i=0;i<toplamIstek;i++){
            saldiriTimi.execute(() -> {
                try (Socket socket = new Socket("localhost",6666);
                PrintWriter out = new PrintWriter(socket.getOutputStream(),true);
                BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream()))
                )
                { // İçeri giren müşteri art arda 100 bilet satın alır (Dükkandan çıkmadan!)
                  for(int j =0;j<100;j++){
                      //RESP formatinda INCR bilet komutunu gonder
                      out.print("*2\r\n$4\r\nINCR\r\n$5\r\nbilet\r\n");
                      out.flush();
                      in.readLine(); // Cevabı almadan diğer bileti isteme
                  }

                } catch (Exception e){
                    System.out.println("Baglanti koptu!");
                }
            });
        }
        saldiriTimi.shutdown();
        saldiriTimi.awaitTermination(1,TimeUnit.MINUTES);

        long endTime = System.currentTimeMillis();
        System.out.println("Toplam sure:" + (endTime-startTime) + "ms");
    }
}
