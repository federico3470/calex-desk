using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.Net;
using System.Net.NetworkInformation;
using System.Net.Sockets;
using System.Runtime.InteropServices;
using System.Text;
using System.Threading;
using System.Web.Script.Serialization;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Interop;
using System.Windows.Media;
using System.Windows.Media.Imaging;
using System.Windows.Threading;

/// <summary>
/// Lo nuevo de la 1.14 que llega del celular en JSON: sus notificaciones (con respuesta), lo copiado,
/// la cámara por Wi-Fi y los datos para prender la PC con Wake on LAN.
/// </summary>
static class Extras
{
    static readonly JavaScriptSerializer json = new JavaScriptSerializer { MaxJsonLength = 1 << 22 };
    public static Func<Enlace> Enlace = delegate { return null; };
    public static Dispatcher Hilo;

    public static string Json(Dictionary<string, object> d) { return json.Serialize(d); }

    static void Decir(Dictionary<string, object> d)
    {
        Enlace e = Enlace();
        if (e != null) e.Decir(Json(d));
    }

    static string S(Dictionary<string, object> d, string k)
    {
        object o;
        return d.TryGetValue(k, out o) && o != null ? Convert.ToString(o) : "";
    }

    /// <summary>Devuelve true si el mensaje era de los nuevos.</summary>
    public static bool Atender(string m)
    {
        if (!m.StartsWith("{")) return false;
        Dictionary<string, object> d;
        try { d = json.Deserialize<Dictionary<string, object>>(m); } catch (Exception) { return false; }
        if (d == null) return false;
        switch (S(d, "t"))
        {
            case "aviso":
                if (Opciones.Si("avisos")) Hilo.BeginInvoke(new Action(delegate { Cartel.Mostrar(S(d, "k"), S(d, "app"), S(d, "titulo"), S(d, "texto"), S(d, "r") == "True"); }));
                return true;
            case "avisoFuera": Hilo.BeginInvoke(new Action(delegate { Cartel.Quitar(S(d, "k")); })); return true;
            case "respondido": Hilo.BeginInvoke(new Action(delegate { Cartel.Quitar(S(d, "k")); })); return true;
            case "noRespondido": Hilo.BeginInvoke(new Action(delegate { Cartel.Error(S(d, "k"), S(d, "s")); })); return true;
            case "copiar": Hilo.BeginInvoke(new Action(delegate { Portapapeles.Llego(S(d, "s")); })); return true;
            case "camara": Hilo.BeginInvoke(new Action(delegate { Visor.Poner(S(d, "s")); })); return true;
            case "musicaCel":
                Hilo.BeginInvoke(new Action(delegate { Reproductor.Poner(S(d, "titulo"), S(d, "artista"), S(d, "app"), S(d, "equipo"), S(d, "suena") == "True", Num(d, "pos"), Num(d, "dur"), Num(d, "ritmo")); }));
                return true;
        }
        return false;
    }

    static double Num(Dictionary<string, object> d, string k)
    {
        object o;
        try { return d.TryGetValue(k, out o) && o != null ? Convert.ToDouble(o, System.Globalization.CultureInfo.InvariantCulture) : 0; } catch (Exception) { return 0; }
    }

    /// <summary>Pausar, seguir o pasar de tema en el celular.</summary>
    public static void Orden(string o) { Decir(new Dictionary<string, object> { { "t", "orden" }, { "o", o }, { "pos", 0 } }); }

        public static void Responder(string clave, string texto) { Decir(new Dictionary<string, object> { { "t", "responder" }, { "k", clave }, { "s", texto } }); }
    public static void Descartar(string clave) { Decir(new Dictionary<string, object> { { "t", "descartar" }, { "k", clave } }); }
    public static void Copiado(string texto) { Decir(new Dictionary<string, object> { { "t", "copiar" }, { "s", texto } }); }

    /// <summary>
    /// Con qué placas de red se puede prender la PC y a qué direcciones mandar la señal. Las de cable primero:
    /// por Wi-Fi casi ninguna PC prende estando apagada.
    /// </summary>
    public static string Equipo()
    {
        List<string> cable = new List<string>(), aire = new List<string>(), difusion = new List<string>();
        foreach (NetworkInterface r in NetworkInterface.GetAllNetworkInterfaces())
        {
            string q = (r.Description + " " + r.Name).ToLowerInvariant();
            if (q.Contains("virtual") || q.Contains("hyper-v") || q.Contains("vmware") || q.Contains("virtualbox") || q.Contains("bluetooth") || q.Contains("tap-") || q.Contains("vpn") || q.Contains("loopback")) continue;
            bool esCable = r.NetworkInterfaceType == NetworkInterfaceType.Ethernet || r.NetworkInterfaceType == NetworkInterfaceType.GigabitEthernet;
            if (!esCable && r.NetworkInterfaceType != NetworkInterfaceType.Wireless80211) continue;
            byte[] mac = r.GetPhysicalAddress().GetAddressBytes();
            if (mac.Length != 6) continue;
            (esCable ? cable : aire).Add(BitConverter.ToString(mac).Replace("-", ":"));
            if (r.OperationalStatus != OperationalStatus.Up) continue;
            foreach (UnicastIPAddressInformation u in r.GetIPProperties().UnicastAddresses)
            {
                if (u.Address.AddressFamily != AddressFamily.InterNetwork || u.IPv4Mask == null) continue;
                byte[] ip = u.Address.GetAddressBytes(), m = u.IPv4Mask.GetAddressBytes();
                for (int i = 0; i < 4; i++) ip[i] = (byte)(ip[i] | ~m[i]);
                string b = new IPAddress(ip).ToString();
                if (!difusion.Contains(b)) difusion.Add(b);
            }
        }
        cable.AddRange(aire);
        return Json(new Dictionary<string, object> { { "t", "equipo" }, { "mac", string.Join(",", cable) }, { "bc", string.Join(",", difusion) }, { "nombre", Environment.MachineName } });
    }

    /// <summary>
    /// Deja Windows listo para que la placa de red prenda la PC: activa Wake on LAN en las placas de cable y apaga el
    /// inicio rápido, que en muchas PC lo bloquea. Pide permiso de administrador. La BIOS se configura a mano.
    /// </summary>
    public static void PrepararParaPrender()
    {
        string ps = "$ErrorActionPreference='SilentlyContinue';"
            + "Get-NetAdapter -Physical | Where-Object { $_.MediaType -eq '802.3' } | ForEach-Object {"
            + " Set-NetAdapterPowerManagement -Name $_.Name -WakeOnMagicPacket Enabled;"
            + " Set-NetAdapterAdvancedProperty -Name $_.Name -RegistryKeyword '*WakeOnMagicPacket' -RegistryValue 1;"
            + " Set-NetAdapterAdvancedProperty -Name $_.Name -RegistryKeyword 'S5WakeOnLan' -RegistryValue 1;"
            + " powercfg /deviceenablewake $_.InterfaceDescription };"
            + "reg add 'HKLM\\SYSTEM\\CurrentControlSet\\Control\\Session Manager\\Power' /v HiberbootEnabled /t REG_DWORD /d 0 /f";
        try
        {
            Process.Start(new ProcessStartInfo("powershell.exe", "-NoProfile -WindowStyle Hidden -EncodedCommand " + Convert.ToBase64String(Encoding.Unicode.GetBytes(ps))) { UseShellExecute = true, Verb = "runas", WindowStyle = ProcessWindowStyle.Hidden });
            MessageBox.Show("Listo del lado de Windows.\n\nFalta un paso en la BIOS: activá «Wake on LAN» (a veces se llama «Power On By PCI-E» o «Resume by LAN»).\n\nY dejá la PC conectada al router con cable: por Wi-Fi casi ninguna prende estando apagada.", "Prender desde el celular");
        }
        catch (System.ComponentModel.Win32Exception) { } // dijiste que no al permiso
    }
}

// ---------- notificaciones del celular ----------

/// <summary>Cartel abajo a la derecha, uno arriba del otro. Si la app lo permite, se responde desde acá.</summary>
class Cartel : Window
{
    static readonly List<Cartel> todos = new List<Cartel>();
    readonly string clave;
    readonly TextBlock error;
    readonly DispatcherTimer reloj = new DispatcherTimer { Interval = TimeSpan.FromSeconds(12) };
    TextBox respuesta;

    static SolidColorBrush Color(uint c) { return new SolidColorBrush(System.Windows.Media.Color.FromArgb((byte)(c >> 24), (byte)(c >> 16), (byte)(c >> 8), (byte)c)); }

    Cartel(string clave, string app, string titulo, string texto, bool responde)
    {
        this.clave = clave;
        Width = 380; SizeToContent = SizeToContent.Height; WindowStyle = WindowStyle.None; AllowsTransparency = true; Background = Brushes.Transparent;
        Topmost = true; ShowInTaskbar = false; ShowActivated = false; ResizeMode = ResizeMode.NoResize;
        FontFamily = new FontFamily("Segoe UI Variable Text, Segoe UI"); Foreground = Brushes.White;
        StackPanel s = new StackPanel();
        DockPanel cabeza = new DockPanel();
        Button cerrar = Boton("✕", false);
        cerrar.Padding = new Thickness(8, 2, 8, 2);
        cerrar.ToolTip = "Descartar en el celular";
        cerrar.Click += delegate { Extras.Descartar(clave); Cerrar(); };
        DockPanel.SetDock(cerrar, Dock.Right);
        cabeza.Children.Add(cerrar);
        cabeza.Children.Add(new TextBlock { Text = (app == "" ? "Celular" : app).ToUpperInvariant(), FontSize = 12, FontWeight = FontWeights.SemiBold, Foreground = Color(0xFFF2E6CE), VerticalAlignment = VerticalAlignment.Center });
        s.Children.Add(cabeza);
        if (titulo != "") s.Children.Add(new TextBlock { Text = titulo, FontSize = 17, FontWeight = FontWeights.SemiBold, TextTrimming = TextTrimming.CharacterEllipsis, Margin = new Thickness(0, 4, 0, 0) });
        if (texto != "") s.Children.Add(new TextBlock { Text = texto, FontSize = 15, TextWrapping = TextWrapping.Wrap, MaxHeight = 120, TextTrimming = TextTrimming.CharacterEllipsis, Foreground = Color(0xFFE6E2DA), Margin = new Thickness(0, 2, 0, 0) });
        error = new TextBlock { FontSize = 13, Foreground = Color(0xFFFF8A80), TextWrapping = TextWrapping.Wrap, Visibility = Visibility.Collapsed, Margin = new Thickness(0, 6, 0, 0) };
        s.Children.Add(error);
        if (responde)
        {
            DockPanel fila = new DockPanel { Margin = new Thickness(0, 10, 0, 0) };
            Button enviar = Boton("Responder", true);
            DockPanel.SetDock(enviar, Dock.Right);
            respuesta = new TextBox { FontSize = 15, Padding = new Thickness(10, 7, 10, 7), Margin = new Thickness(0, 0, 8, 0), Background = Color(0x33FFFFFF), Foreground = Brushes.White, CaretBrush = Brushes.White, BorderThickness = new Thickness(0), VerticalContentAlignment = VerticalAlignment.Center };
            System.Windows.Automation.AutomationProperties.SetName(respuesta, "Respuesta");
            Action mandar = delegate
            {
                string t = respuesta.Text.Trim();
                if (t == "") { respuesta.Focus(); return; }
                Extras.Responder(clave, t);
                respuesta.IsEnabled = enviar.IsEnabled = false;
                enviar.Content = "Enviando…";
            };
            enviar.Click += delegate { mandar(); };
            respuesta.KeyDown += delegate(object o, KeyEventArgs e) { if (e.Key == Key.Enter) { mandar(); e.Handled = true; } else if (e.Key == Key.Escape) Cerrar(); };
            respuesta.GotKeyboardFocus += delegate { reloj.Stop(); };
            fila.Children.Add(enviar);
            fila.Children.Add(respuesta);
            s.Children.Add(fila);
        }
        // vidrio oscuro con el borde iluminado arriba, como en el celular
        Content = new Border
        {
            CornerRadius = new CornerRadius(20), Padding = new Thickness(18, 14, 14, 16), Margin = new Thickness(0, 0, 0, 10), Child = s,
            Background = new LinearGradientBrush(System.Windows.Media.Color.FromArgb(0xF0, 0x2A, 0x28, 0x26), System.Windows.Media.Color.FromArgb(0xF0, 0x16, 0x15, 0x13), 90),
            BorderThickness = new Thickness(1),
            BorderBrush = new LinearGradientBrush(System.Windows.Media.Color.FromArgb(0x80, 0xFF, 0xFF, 0xFF), System.Windows.Media.Color.FromArgb(0x14, 0xFF, 0xFF, 0xFF), 90),
        };
        reloj.Tick += delegate { if (!IsMouseOver && (respuesta == null || !respuesta.IsKeyboardFocused)) Cerrar(); };
        MouseEnter += delegate { reloj.Stop(); };
        MouseLeave += delegate { if (respuesta == null || !respuesta.IsKeyboardFocused) reloj.Start(); };
        MouseLeftButtonUp += delegate { if (respuesta != null) { Activate(); respuesta.Focus(); } };
    }

    Button Boton(string t, bool lleno)
    {
        Button b = new Button { Content = t, FontSize = 14, Padding = new Thickness(14, 7, 14, 7), Cursor = Cursors.Hand, BorderThickness = new Thickness(0), Foreground = lleno ? Color(0xFF141210) : Brushes.White, Background = lleno ? Color(0xFFF2E6CE) : Brushes.Transparent, FontWeight = lleno ? FontWeights.SemiBold : FontWeights.Normal };
        FrameworkElementFactory f = new FrameworkElementFactory(typeof(Border));
        f.SetValue(Border.CornerRadiusProperty, new CornerRadius(10));
        f.SetValue(Border.BackgroundProperty, new TemplateBindingExtension(BackgroundProperty));
        f.SetValue(Border.PaddingProperty, new TemplateBindingExtension(PaddingProperty));
        FrameworkElementFactory c = new FrameworkElementFactory(typeof(ContentPresenter));
        c.SetValue(HorizontalAlignmentProperty, HorizontalAlignment.Center);
        c.SetValue(VerticalAlignmentProperty, VerticalAlignment.Center);
        f.AppendChild(c);
        b.Template = new ControlTemplate(typeof(Button)) { VisualTree = f };
        return b;
    }

    public static void Mostrar(string clave, string app, string titulo, string texto, bool responde)
    {
        Quitar(clave); // la misma notificación, actualizada
        Cartel c = new Cartel(clave, app, titulo, texto, responde);
        todos.Add(c);
        while (todos.Count > 4) todos[0].Cerrar();
        c.Show();
        c.reloj.Start();
        Acomodar();
        System.Media.SystemSounds.Asterisk.Play();
    }

    public static void Quitar(string clave) { foreach (Cartel c in todos.ToArray()) if (c.clave == clave) c.Cerrar(); }

    public static void Error(string clave, string texto)
    {
        foreach (Cartel c in todos)
            if (c.clave == clave)
            {
                c.error.Text = texto;
                c.error.Visibility = Visibility.Visible;
                Acomodar();
            }
    }

    void Cerrar()
    {
        reloj.Stop();
        todos.Remove(this);
        Close();
        Acomodar();
    }

    static void Acomodar()
    {
        Rect r = SystemParameters.WorkArea;
        double y = r.Bottom - 6;
        for (int i = todos.Count - 1; i >= 0; i--)
        {
            Cartel c = todos[i];
            c.UpdateLayout();
            double alto = c.ActualHeight > 0 ? c.ActualHeight : 150;
            y -= alto;
            c.Left = r.Right - c.Width - 14;
            c.Top = y;
        }
    }
}

// ---------- portapapeles compartido ----------

/// <summary>Lo que copiás en la PC llega a los celulares, y al revés. Solo texto.</summary>
static class Portapapeles
{
    [DllImport("user32.dll")] static extern bool AddClipboardFormatListener(IntPtr h);
    static string ultimo;

    public static void Escuchar(Window v)
    {
        IntPtr h = new WindowInteropHelper(v).Handle;
        AddClipboardFormatListener(h);
        HwndSource.FromHwnd(h).AddHook(delegate(IntPtr w, int msj, IntPtr a, IntPtr b, ref bool hecho)
        {
            if (msj == 0x031D) v.Dispatcher.BeginInvoke(new Action(Cambio), DispatcherPriority.Background);
            return IntPtr.Zero;
        });
    }

    static void Cambio()
    {
        if (!Opciones.Si("portapapeles")) return;
        string t = null;
        for (int i = 0; i < 4 && t == null; i++)
            try { t = Clipboard.ContainsText() ? Clipboard.GetText() : ""; }
            catch (COMException) { Thread.Sleep(40); } // otro programa lo tiene abierto
        if (string.IsNullOrEmpty(t) || t == ultimo || t.Length > 200000) return;
        ultimo = t;
        Extras.Copiado(t);
    }

    public static void Llego(string t)
    {
        if (t == "" || t == ultimo || !Opciones.Si("portapapeles")) return;
        ultimo = t;
        for (int i = 0; i < 4; i++)
            try { Clipboard.SetDataObject(t, true); return; }
            catch (COMException) { Thread.Sleep(40); }
    }
}

// ---------- la cámara del celular ----------

/// <summary>
/// Muestra la cámara del celular, que llega por el Wi-Fi como MJPEG. Para usarla en Zoom, Meet o Discord,
/// OBS la toma (como ventana o con la dirección) y la pasa por su cámara virtual.
/// </summary>
class Visor : Window
{
    static Visor abierto;
    readonly Image imagen = new Image { Stretch = Stretch.Uniform };
    readonly TextBlock estado = new TextBlock { Foreground = Brushes.White, FontSize = 15, VerticalAlignment = VerticalAlignment.Center };
    readonly string direccion;
    volatile bool cerrado, pintando;

    Visor(string url)
    {
        direccion = url;
        Title = "Cámara del celular · Calex Desk";
        Width = 960; Height = 600; Background = Brushes.Black; Foreground = Brushes.White;
        FontFamily = new FontFamily("Segoe UI Variable Text, Segoe UI");
        DockPanel d = new DockPanel();
        DockPanel barra = new DockPanel { Background = new SolidColorBrush(System.Windows.Media.Color.FromRgb(0x1B, 0x19, 0x17)) };
        Button copiar = new Button { Content = "Copiar dirección para OBS", Padding = new Thickness(14, 8, 14, 8), Margin = new Thickness(10), Cursor = Cursors.Hand };
        copiar.Click += delegate { try { Clipboard.SetText(direccion); estado.Text = "Copiada. En OBS: Fuente → Multimedia → desmarcá «Archivo local» y pegala. Después, «Iniciar cámara virtual»."; } catch (COMException) { } };
        DockPanel.SetDock(copiar, Dock.Right);
        barra.Children.Add(copiar);
        estado.Margin = new Thickness(16, 0, 0, 0);
        estado.TextTrimming = TextTrimming.CharacterEllipsis;
        estado.Text = "Conectando con la cámara…";
        barra.Children.Add(estado);
        DockPanel.SetDock(barra, Dock.Bottom);
        d.Children.Add(barra);
        d.Children.Add(imagen);
        Content = d;
        Closed += delegate { cerrado = true; if (abierto == this) abierto = null; };
        new Thread(Recibir) { IsBackground = true }.Start();
    }

    public static void Poner(string url)
    {
        if (abierto != null) { abierto.cerrado = true; abierto.Close(); abierto = null; }
        if (url == "") return;
        if (!url.StartsWith("http://")) return; // solo la red de tu casa
        abierto = new Visor(url);
        abierto.Show();
        abierto.Activate();
    }

    void Estado(string t) { Dispatcher.BeginInvoke(new Action(delegate { estado.Text = t; })); }

    /// <summary>Lee la secuencia de JPEG: cada uno trae su largo en la cabecera.</summary>
    void Recibir()
    {
        while (!cerrado)
        {
            try
            {
                HttpWebRequest q = (HttpWebRequest)WebRequest.Create(direccion);
                q.Proxy = null; // es la red local
                q.Timeout = 8000;
                q.ReadWriteTimeout = 8000;
                using (WebResponse r = q.GetResponse())
                using (Stream s = new BufferedStream(r.GetResponseStream(), 1 << 16))
                {
                    Estado("Cámara conectada por Wi-Fi");
                    while (!cerrado)
                    {
                        int largo = -1;
                        for (string l = Linea(s); l != null; l = Linea(s))
                        {
                            if (l.StartsWith("Content-Length:", StringComparison.OrdinalIgnoreCase)) largo = int.Parse(l.Substring(15).Trim());
                            else if (l == "" && largo >= 0) break;
                        }
                        if (largo < 0 || largo > 8 << 20) throw new IOException("se cortó");
                        byte[] b = new byte[largo];
                        for (int i = 0, k; i < largo; i += k) if ((k = s.Read(b, i, largo - i)) <= 0) throw new IOException("se cortó");
                        if (pintando) continue; // si la pantalla va atrasada, se saltea un cuadro
                        pintando = true;
                        BitmapImage f = new BitmapImage();
                        f.BeginInit();
                        f.CacheOption = BitmapCacheOption.OnLoad;
                        f.StreamSource = new MemoryStream(b);
                        f.EndInit();
                        f.Freeze();
                        Dispatcher.BeginInvoke(new Action(delegate { imagen.Source = f; pintando = false; }));
                    }
                }
            }
            catch (Exception)
            {
                if (cerrado) return;
                Estado("No llega la imagen. ¿La PC y el celular están en el mismo Wi-Fi? Reintentando…");
                Thread.Sleep(2000);
            }
        }
    }

    static string Linea(Stream s)
    {
        StringBuilder b = new StringBuilder();
        for (int c; (c = s.ReadByte()) >= 0;)
        {
            if (c == '\n') return b.ToString().TrimEnd('\r');
            if (b.Length > 1024) return "";
            b.Append((char)c);
        }
        return null;
    }
}

// ---------- la música del celular, en la PC ----------

/// <summary>
/// Reproductor chico abajo a la izquierda con lo que suena en el celular: tapa, canción y botones.
/// Aparece cuando suena algo y se va solo un rato después de pausar. Se arrastra a donde quieras.
/// </summary>
class Reproductor : Window
{
    static Reproductor uno;
    readonly Image tapa = new Image { Width = 72, Height = 72, Stretch = Stretch.UniformToFill };
    readonly TextBlock titulo = new TextBlock { FontSize = 16, FontWeight = FontWeights.SemiBold, TextTrimming = TextTrimming.CharacterEllipsis };
    readonly TextBlock artista = new TextBlock { FontSize = 13, TextTrimming = TextTrimming.CharacterEllipsis, Foreground = new SolidColorBrush(System.Windows.Media.Color.FromRgb(0xC8, 0xC2, 0xB8)) };
    readonly TextBlock origen = new TextBlock { FontSize = 11, FontWeight = FontWeights.SemiBold, Foreground = new SolidColorBrush(System.Windows.Media.Color.FromRgb(0xF2, 0xE6, 0xCE)) };
    readonly ProgressBar avance = new ProgressBar { Height = 4, Minimum = 0, Maximum = 1, Margin = new Thickness(0, 8, 0, 0), BorderThickness = new Thickness(0), Background = new SolidColorBrush(System.Windows.Media.Color.FromArgb(0x33, 0xFF, 0xFF, 0xFF)), Foreground = new SolidColorBrush(System.Windows.Media.Color.FromRgb(0xF2, 0xE6, 0xCE)) };
    readonly Button play;
    readonly DispatcherTimer reloj = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(500) }, chau = new DispatcherTimer { Interval = TimeSpan.FromSeconds(10) };
    bool suena, movida;
    double pos, dur, ritmo;
    DateTime desde;

    Reproductor()
    {
        Width = 380; SizeToContent = SizeToContent.Height; WindowStyle = WindowStyle.None; AllowsTransparency = true; Background = Brushes.Transparent;
        Topmost = true; ShowInTaskbar = false; ShowActivated = false; ResizeMode = ResizeMode.NoResize; Foreground = Brushes.White;
        FontFamily = new FontFamily("Segoe UI Variable Text, Segoe UI");
        Title = "Música del celular";
        StackPanel texto = new StackPanel { VerticalAlignment = VerticalAlignment.Center, Margin = new Thickness(14, 0, 0, 0) };
        texto.Children.Add(origen);
        texto.Children.Add(titulo);
        texto.Children.Add(artista);
        StackPanel botones = new StackPanel { Orientation = Orientation.Horizontal, Margin = new Thickness(0, 4, 0, 0) };
        botones.Children.Add(Boton("⏮", "Anterior", delegate { Extras.Orden("antes"); }));
        play = Boton("⏸", "Pausar", delegate { Extras.Orden(suena ? "pausa" : "play"); });
        botones.Children.Add(play);
        botones.Children.Add(Boton("⏭", "Siguiente", delegate { Extras.Orden("sigue"); }));
        texto.Children.Add(botones);
        Button cerrar = Boton("✕", "Ocultar", delegate { Hide(); });
        cerrar.FontSize = 12;
        cerrar.VerticalAlignment = VerticalAlignment.Top;
        DockPanel d = new DockPanel();
        DockPanel.SetDock(cerrar, Dock.Right);
        d.Children.Add(cerrar);
        Border marco = new Border { CornerRadius = new CornerRadius(14), ClipToBounds = true, Child = tapa, Width = 72, Height = 72, Background = new SolidColorBrush(System.Windows.Media.Color.FromRgb(0x2A, 0x28, 0x26)) };
        marco.Clip = new RectangleGeometry(new Rect(0, 0, 72, 72), 14, 14);
        DockPanel.SetDock(marco, Dock.Left);
        d.Children.Add(marco);
        d.Children.Add(texto);
        StackPanel todo = new StackPanel();
        todo.Children.Add(d);
        todo.Children.Add(avance);
        Content = new Border
        {
            CornerRadius = new CornerRadius(22), Padding = new Thickness(14, 12, 10, 14), Child = todo,
            Background = new LinearGradientBrush(System.Windows.Media.Color.FromArgb(0xF0, 0x2A, 0x28, 0x26), System.Windows.Media.Color.FromArgb(0xF0, 0x16, 0x15, 0x13), 90),
            BorderThickness = new Thickness(1),
            BorderBrush = new LinearGradientBrush(System.Windows.Media.Color.FromArgb(0x80, 0xFF, 0xFF, 0xFF), System.Windows.Media.Color.FromArgb(0x14, 0xFF, 0xFF, 0xFF), 90),
        };
        MouseLeftButtonDown += delegate { try { DragMove(); movida = true; } catch (InvalidOperationException) { } };
        reloj.Tick += delegate { Avanzar(); };
        chau.Tick += delegate { chau.Stop(); if (!suena && !IsMouseOver) Hide(); };
    }

    Button Boton(string t, string nombre, Action a)
    {
        Button b = new Button { Content = t, FontSize = 20, Width = 44, Height = 36, Cursor = Cursors.Hand, Foreground = Brushes.White, Background = Brushes.Transparent, BorderThickness = new Thickness(0), ToolTip = nombre };
        System.Windows.Automation.AutomationProperties.SetName(b, nombre);
        FrameworkElementFactory f = new FrameworkElementFactory(typeof(Border));
        f.SetValue(Border.CornerRadiusProperty, new CornerRadius(10));
        f.SetValue(Border.BackgroundProperty, new TemplateBindingExtension(BackgroundProperty));
        FrameworkElementFactory c = new FrameworkElementFactory(typeof(ContentPresenter));
        c.SetValue(HorizontalAlignmentProperty, HorizontalAlignment.Center);
        c.SetValue(VerticalAlignmentProperty, VerticalAlignment.Center);
        f.AppendChild(c);
        b.Template = new ControlTemplate(typeof(Button)) { VisualTree = f };
        b.MouseEnter += delegate { b.Background = new SolidColorBrush(System.Windows.Media.Color.FromArgb(0x26, 0xFF, 0xFF, 0xFF)); };
        b.MouseLeave += delegate { b.Background = Brushes.Transparent; };
        b.Click += delegate { a(); };
        return b;
    }

    void Avanzar()
    {
        double ya = pos + (suena ? (DateTime.UtcNow - desde).TotalMilliseconds * (ritmo <= 0 ? 1 : ritmo) : 0);
        avance.Value = dur > 0 ? Math.Max(0, Math.Min(1, ya / dur)) : 0;
    }

    public static void Poner(string titulo, string artista, string app, string equipo, bool suena, double pos, double dur, double ritmo)
    {
        if (!Opciones.Si("musicaCel")) { if (uno != null) uno.Hide(); return; }
        if (uno == null)
        {
            uno = new Reproductor();
            Enlace.TapaCelular = delegate(byte[] b) { uno.Dispatcher.BeginInvoke(new Action(delegate { uno.PonerTapa(b); })); };
        }
        Reproductor r = uno;
        if (titulo == "") { r.suena = false; r.chau.Start(); return; }
        r.titulo.Text = titulo;
        r.artista.Text = artista;
        r.origen.Text = ((app == "" ? "" : app + " · ") + (equipo == "" ? "celular" : equipo)).ToUpperInvariant();
        r.suena = suena;
        r.pos = pos; r.dur = dur; r.ritmo = ritmo; r.desde = DateTime.UtcNow;
        r.play.Content = suena ? "⏸" : "▶";
        r.play.ToolTip = suena ? "Pausar" : "Reproducir";
        r.Avanzar();
        if (suena)
        {
            r.chau.Stop();
            r.reloj.Start();
            if (!r.IsVisible)
            {
                r.Show();
                if (!r.movida) { Rect w = SystemParameters.WorkArea; r.UpdateLayout(); r.Left = w.Left + 14; r.Top = w.Bottom - (r.ActualHeight > 0 ? r.ActualHeight : 120) - 14; }
            }
        }
        else { r.reloj.Stop(); r.chau.Start(); }
    }

    void PonerTapa(byte[] b)
    {
        if (b.Length == 0) { tapa.Source = null; return; }
        try
        {
            BitmapImage f = new BitmapImage();
            f.BeginInit();
            f.CacheOption = BitmapCacheOption.OnLoad;
            f.StreamSource = new MemoryStream(b);
            f.EndInit();
            f.Freeze();
            tapa.Source = f;
        }
        catch (Exception) { tapa.Source = null; } // llegó una imagen rota
    }

    /// <summary>Sin celular conectado, se esconde.</summary>
    public static void Esconder() { if (uno != null) { uno.suena = false; uno.reloj.Stop(); uno.Hide(); } }
}
