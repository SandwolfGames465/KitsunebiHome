package com.android.cts.kitsunebihome;

import java.io.IOException;
import dadb.*;
import okio.*;

/** Bounded shell-v2 exit reader, not a transport opener or operation authorization.
 * Caller owns raw stream closure and an independent wall-clock deadline.
 * Never use Dadb.shell/readAll here: it accumulates all stdout/stderr.
 */
final class BoundedAdbShell {
    static int readExit(final AdbStream raw)throws IOException {
        if(raw==null)throw new IllegalArgumentException("Stream required");
        final BufferedSource bounded=Okio.buffer(new ForwardingSource(raw.getSource()){
            long remaining=BackendOperations.MAX_OUTPUT_BYTES;
            public long read(Buffer sink,long count)throws IOException {
                if(count<0)throw new IllegalArgumentException("Negative count");
                if(count==0)return 0;
                if(remaining==0)throw new IOException("Shell reply exceeds wire budget");
                long n=super.read(sink,Math.min(count,remaining));
                if(n>0)remaining-=n;
                return n;
            }
        });
        // Retain the maintained library parser, but cap bytes before it can buffer an
        // attacker-declared frame length. Budget includes headers and empty frames.
        AdbShellStream shell=new AdbShellStream(new AdbStream(){
            public BufferedSource getSource(){return bounded;}
            public BufferedSink getSink(){return raw.getSink();}
            public void close()throws Exception{raw.close();}
        });
        while(true){
            AdbShellPacket packet=shell.read();
            if(packet instanceof AdbShellPacket.Exit){
                byte[] payload=packet.getPayload();
                if(payload.length!=1)throw new IOException("Invalid exit frame");
                return payload[0]&255;
            }
            // No captured output. Stdout/stderr packets are discarded as they arrive.
        }
    }
    private BoundedAdbShell(){}
}
