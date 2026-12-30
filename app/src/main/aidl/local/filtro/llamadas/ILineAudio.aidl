package local.filtro.llamadas;
import android.os.ParcelFileDescriptor;
interface ILineAudio {
    String grantCallAccess() = 0;
    String capability() = 1;
    ParcelFileDescriptor start(String callId, in @nullable ParcelFileDescriptor recording) = 2;
    void play(String callId, in byte[] pcm) = 3;
    int pendingMs(String callId) = 4;
    void clear(String callId) = 5;
    void stop(String callId) = 6;
    String setupSystemPermissions() = 8;
    String deviceDiagnostics() = 9;
    /** Starts ListenService as the shell; empty when it worked. */
    String startListening() = 10;
    /** Whether Android asks before letting wireless debugging run on this Wi-Fi: 1 no longer, 2 still, 0 when there is no telling. */
    int wirelessAllowed() = 11;
    void destroy() = 16777114;
}
