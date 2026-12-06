using System;
using System.IO;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Media;
using System.Windows.Threading;

/// <summary>Modo concentración: un temporizador arriba de todo, sin avisos en la PC ni en el celular hasta que termine.</summary>
static class Foco
{
    public static Action<string> Decir = delegate { };
    public static Action<string> Avisar = delegate { };
    public static Action Cambio = delegate { };
    static DateTime fin;
    static Window ventana;
    static TextBlock reloj;
    static DispatcherTimer tic;

    public static bool Activo { get { return ventana != null; } }

    public static void Empezar(int minutos)
    {
        fin = DateTime.Now.AddMinutes(minutos);
        if (ventana == null) Armar();
        Pintar();
        Reenviar();
        Cambio();
    }

    /// <summary>Al conectarse el celular a mitad del tiempo, también lo muestra.</summary>
    public static void Reenviar()
    {
        long ms = Activo ? (long)Math.Max(0, (fin - DateTime.Now).TotalMilliseconds) : 0;
        Decir("{\"t\":\"foco\",\"ms\":" + ms + "}");
    }

    public static void Parar(bool termino)
    {
        if (ventana == null) return;
        tic.Stop();
        ventana.Close();
        ventana = null;
        Reenviar();
        Cambio();
        if (termino) Avisar("Terminó el tiempo de concentración.");
    }

    static void Armar()
    {
        reloj = new TextBlock { FontSize = 26, FontWeight = FontWeights.SemiBold, Foreground = Brushes.White, VerticalAlignment = VerticalAlignment.Center, FontFamily = new FontFamily("Segoe UI Variable Display, Segoe UI") };
        Button terminar = new Button { Content = "Terminar", Margin = new Thickness(16, 0, 0, 0), Padding = new Thickness(12, 5, 12, 5), Background = new SolidColorBrush(Color.FromRgb(0x4A, 0x46, 0x41)), Foreground = Brushes.White, BorderThickness = new Thickness(0), Cursor = System.Windows.Input.Cursors.Hand, VerticalAlignment = VerticalAlignment.Center };
        terminar.Click += delegate { Parar(false); };
        StackPanel fila = new StackPanel { Orientation = Orientation.Horizontal };
        fila.Children.Add(new TextBlock { Text = "Concentración", Foreground = new SolidColorBrush(Color.FromRgb(0xB8, 0xB2, 0xA8)), FontSize = 14, VerticalAlignment = VerticalAlignment.Center, Margin = new Thickness(0, 0, 14, 0) });
        fila.Children.Add(reloj);
        fila.Children.Add(terminar);
        ventana = new Window
        {
            WindowStyle = WindowStyle.None, AllowsTransparency = true, Background = Brushes.Transparent, Topmost = true, ShowInTaskbar = false,
            ShowActivated = false, SizeToContent = SizeToContent.WidthAndHeight, ResizeMode = ResizeMode.NoResize,
            Content = new Border { CornerRadius = new CornerRadius(16), Background = new SolidColorBrush(Color.FromArgb(0xF0, 0x1B, 0x19, 0x17)), Padding = new Thickness(20, 10, 12, 10), Child = fila }
        };
        ventana.MouseLeftButtonDown += delegate { try { ventana.DragMove(); } catch (InvalidOperationException) { } };
        ventana.Loaded += delegate { ventana.Left = (SystemParameters.WorkArea.Width - ventana.ActualWidth) / 2; ventana.Top = 14; };
        ventana.Show();
        tic = new DispatcherTimer { Interval = TimeSpan.FromSeconds(1) };
        tic.Tick += delegate { Pintar(); };
        tic.Start();
    }

    static void Pintar()
    {
        TimeSpan r = fin - DateTime.Now;
        if (r <= TimeSpan.Zero) { Parar(true); return; }
        reloj.Text = (int)r.TotalMinutes + ":" + r.Seconds.ToString("00");
    }
}

/// <summary>La batería del celular conectado.</summary>
static class Bateria
{
    public static Action<int, bool> Mostrar = delegate { };
    public static Action<string> Avisar = delegate { };
    static bool avisado;

    public static void Llego(int n, bool carga)
    {
        Mostrar(n, carga);
        if (carga || n > 25) avisado = false;
        else if (n <= 20 && !avisado) { avisado = true; Avisar("Al celular le queda " + n + " % de batería."); }
    }

    public static void Fuera() { Mostrar(-1, false); avisado = false; }
}

/// <summary>El respaldo semanal del celular: fotos y lo que Calex recuerda. Llega con un prefijo y va a su carpeta.</summary>
static class Respaldo
{
    public const string Prefijo = "CalexRespaldo ";

    public static string Raiz
    {
        get
        {
            string d = @"D:\Calex-Respaldo";
            return Directory.Exists(d) ? d : Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.MyDocuments), "Calex-Respaldo");
        }
    }

    /// <summary>«CalexRespaldo fotos~IMG_1.jpg» va a Raiz\celular\fotos\IMG_1.jpg.</summary>
    public static string Destino(string nombre)
    {
        string resto = nombre.Substring(Prefijo.Length);
        int i = resto.IndexOf('~');
        string sub = i > 0 ? resto.Substring(0, i) : "otros", archivo = i > 0 ? resto.Substring(i + 1) : resto;
        if (sub != "fotos" && sub != "memoria") sub = "otros"; // nunca otra carpeta
        archivo = archivo.Trim().TrimStart('.');
        if (archivo == "") archivo = "archivo";
        foreach (char c in Path.GetInvalidFileNameChars()) { sub = sub.Replace(c, '_'); archivo = archivo.Replace(c, '_'); }
        string d = Path.Combine(Raiz, "celular", sub);
        Directory.CreateDirectory(d);
        return Path.Combine(d, archivo);
    }
}
