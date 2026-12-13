// posts mouse wheel notches to the test game window in the background: wheel X Y NOTCHES (client pixels, + is up)
using System;
using System.Diagnostics;
using System.Runtime.InteropServices;
using System.Threading;

class Wheel
{
    [DllImport("user32.dll")] static extern bool PostMessage(IntPtr h, uint msg, IntPtr w, IntPtr l);
    [DllImport("user32.dll")] static extern bool ClientToScreen(IntPtr h, ref POINT p);
    [StructLayout(LayoutKind.Sequential)] struct POINT { public int X, Y; }
    const uint WM_MOUSEMOVE = 0x200, WM_MOUSEWHEEL = 0x20A;

    static int Main(string[] a)
    {
        string pid = Environment.GetEnvironmentVariable("GAMECTL_PID");
        if (string.IsNullOrEmpty(pid)) { Console.Error.WriteLine("set GAMECTL_PID"); return 2; }
        IntPtr h = Process.GetProcessById(int.Parse(pid)).MainWindowHandle;
        if (h == IntPtr.Zero) { Console.Error.WriteLine("no window"); return 2; }
        int x = int.Parse(a[0]), y = int.Parse(a[1]), n = int.Parse(a[2]);
        IntPtr xy = (IntPtr)((y << 16) | (x & 0xFFFF));
        PostMessage(h, WM_MOUSEMOVE, IntPtr.Zero, xy);
        Thread.Sleep(80);
        POINT p = new POINT { X = x, Y = y };
        ClientToScreen(h, ref p);
        IntPtr sxy = (IntPtr)((p.Y << 16) | (p.X & 0xFFFF));
        int delta = n > 0 ? 120 : -120;
        for (int i = 0; i < Math.Abs(n); i++)
        {
            PostMessage(h, WM_MOUSEWHEEL, (IntPtr)(delta << 16), sxy);
            Thread.Sleep(90);
        }
        return 0;
    }
}
