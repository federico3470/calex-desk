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
using System.Windows.Media.Animation;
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
    public static Action<string, int, string> Rapido = delegate { };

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
                if (!Foco.Activo) Luces.Momento("00C8FF", 2500);
                if (Opciones.Si("avisos") && !Foco.Activo) Hilo.BeginInvoke(new Action(delegate { Cartel.Mostrar(S(d, "k"), S(d, "app"), S(d, "titulo"), S(d, "texto"), S(d, "r") == "True"); }));
                return true;
            case "bateria": { int n = (int)Num(d, "n"); bool c = S(d, "carga") == "True"; Hilo.BeginInvoke(new Action(delegate { Bateria.Llego(n, c); })); return true; }
            case "rapido": Rapido(S(d, "ip"), (int)Num(d, "puerto"), S(d, "k")); return true;
            case "foco": if (Num(d, "ms") <= 0) Hilo.BeginInvoke(new Action(delegate { Foco.Parar(false); })); return true;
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
    public static void Sonar() { Decir(new Dictionary<string, object> { { "t", "sonar" }, { "s", "" } }); }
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
/// <summary>Aviso del celular con el estilo de iOS, igual que los de Dot: vidrio desenfocado, esquinas redondas, logo, hora y rebote.</summary>
class Cartel : Window
{
    static readonly List<Cartel> todos = new List<Cartel>();
    readonly string clave;
    readonly TextBlock error;
    readonly DispatcherTimer reloj = new DispatcherTimer { Interval = TimeSpan.FromSeconds(12) };
    readonly Border placa, cerrar;
    readonly ImageBrush vidrio;
    TextBox respuesta;
    const double Ancho = 384, M = 24;

    static SolidColorBrush B(byte a, byte r, byte g, byte b) { return new SolidColorBrush(System.Windows.Media.Color.FromArgb(a, r, g, b)); }
    static FontFamily Letra = new FontFamily("Segoe UI Variable Text, Segoe UI");
    static TextBlock T(string t, double s, Brush c, FontWeight p) { return new TextBlock { Text = t, FontSize = s, Foreground = c, FontWeight = p, FontFamily = Letra, TextTrimming = TextTrimming.CharacterEllipsis }; }

    Cartel(string clave, string app, string titulo, string texto, bool responde)
    {
        this.clave = clave;
        if (app == "") app = "Celular";
        Width = Ancho + M * 2; SizeToContent = SizeToContent.Height; WindowStyle = WindowStyle.None; AllowsTransparency = true; Background = Brushes.Transparent;
        Topmost = true; ShowInTaskbar = false; ShowActivated = false; ResizeMode = ResizeMode.NoResize; UseLayoutRounding = true;

        // logo: la inicial de la app sobre un degradado, en un cuadrado redondeado
        Border logo = new Border { Width = 42, Height = 42, CornerRadius = new CornerRadius(12.6), VerticalAlignment = VerticalAlignment.Top, Margin = new Thickness(0, 2, 0, 0),
            Background = new LinearGradientBrush(System.Windows.Media.Color.FromRgb(91, 140, 255), System.Windows.Media.Color.FromRgb(122, 82, 220), 45) };
        TextBlock inicial = T(app.Substring(0, 1).ToUpper(), 19, Brushes.White, FontWeights.SemiBold);
        inicial.HorizontalAlignment = HorizontalAlignment.Center; inicial.VerticalAlignment = VerticalAlignment.Center;
        logo.Child = inicial;

        StackPanel s = new StackPanel { Margin = new Thickness(13, 0, 0, 0) };
        DockPanel cabeza = new DockPanel();
        TextBlock hora = T("ahora", 11.5, B(150, 255, 255, 255), FontWeights.Normal);
        hora.Margin = new Thickness(8, 0, 0, 0);
        DockPanel.SetDock(hora, Dock.Right);
        cabeza.Children.Add(hora);
        cabeza.Children.Add(T(app, 11.5, B(170, 255, 255, 255), FontWeights.SemiBold));
        s.Children.Add(cabeza);
        if (titulo != "") { TextBlock t = T(titulo, 14, Brushes.White, FontWeights.SemiBold); t.Margin = new Thickness(0, 2, 0, 0); s.Children.Add(t); }
        if (texto != "") { TextBlock x = T(texto, 13, B(215, 255, 255, 255), FontWeights.Normal); x.TextWrapping = TextWrapping.Wrap; x.LineHeight = 18; x.MaxHeight = 18 * 4; s.Children.Add(x); }
        error = T("", 12.5, B(255, 255, 138, 128), FontWeights.Normal);
        error.TextWrapping = TextWrapping.Wrap; error.Visibility = Visibility.Collapsed; error.Margin = new Thickness(0, 6, 0, 0);
        s.Children.Add(error);
        if (responde)
        {
            DockPanel fila = new DockPanel { Margin = new Thickness(0, 10, 0, 0) };
            Button enviar = Boton("Enviar");
            DockPanel.SetDock(enviar, Dock.Right);
            respuesta = new TextBox { FontSize = 13.5, FontFamily = Letra, Padding = new Thickness(12, 7, 12, 7), Margin = new Thickness(0, 0, 8, 0), Background = B(46, 255, 255, 255), Foreground = Brushes.White, CaretBrush = Brushes.White, BorderThickness = new Thickness(0), VerticalContentAlignment = VerticalAlignment.Center };
            respuesta.Template = Redondo(typeof(TextBox), 16);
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
        Grid g = new Grid();
        g.ColumnDefinitions.Add(new ColumnDefinition { Width = GridLength.Auto });
        g.ColumnDefinitions.Add(new ColumnDefinition());
        g.Children.Add(logo);
        Grid.SetColumn(s, 1);
        g.Children.Add(s);

        // vidrio: lo que hay detrás, desenfocado, con un tinte oscuro y el borde iluminado
        vidrio = new ImageBrush { ViewportUnits = BrushMappingMode.Absolute, Stretch = Stretch.Fill, TileMode = TileMode.FlipXY };
        LinearGradientBrush tinte = new LinearGradientBrush { StartPoint = new Point(0, 0), EndPoint = new Point(.35, 1) };
        tinte.GradientStops.Add(new GradientStop(System.Windows.Media.Color.FromArgb(174, 62, 62, 74), 0));
        tinte.GradientStops.Add(new GradientStop(System.Windows.Media.Color.FromArgb(212, 24, 24, 30), 1));
        LinearGradientBrush borde = new LinearGradientBrush { StartPoint = new Point(0, 0), EndPoint = new Point(.6, 1) };
        borde.GradientStops.Add(new GradientStop(System.Windows.Media.Color.FromArgb(120, 255, 255, 255), 0));
        borde.GradientStops.Add(new GradientStop(System.Windows.Media.Color.FromArgb(22, 255, 255, 255), .45));
        borde.GradientStops.Add(new GradientStop(System.Windows.Media.Color.FromArgb(55, 255, 255, 255), 1));
        CornerRadius radio = new CornerRadius(28);
        Grid capas = new Grid();
        capas.Children.Add(new Border { CornerRadius = radio, Background = B(255, 28, 28, 34), Effect = new System.Windows.Media.Effects.DropShadowEffect { BlurRadius = 30, ShadowDepth = 9, Direction = 270, Opacity = .38, Color = Colors.Black } });
        capas.Children.Add(new Border { CornerRadius = radio, Background = vidrio });
        capas.Children.Add(new Border { CornerRadius = radio, Background = tinte, BorderBrush = borde, BorderThickness = new Thickness(1.2), Padding = new Thickness(16, 15, 18, 15), Child = g });

        // la ✕ solo aparece con el mouse encima, como en iOS
        cerrar = new Border { Width = 22, Height = 22, CornerRadius = new CornerRadius(11), Background = B(230, 70, 70, 78), BorderBrush = B(60, 255, 255, 255), BorderThickness = new Thickness(1),
            HorizontalAlignment = HorizontalAlignment.Left, VerticalAlignment = VerticalAlignment.Top, Margin = new Thickness(-7, -7, 0, 0), Cursor = Cursors.Hand, Opacity = 0, ToolTip = "Descartar en el celular" };
        TextBlock equis = T("✕", 10, Brushes.White, FontWeights.SemiBold);
        equis.HorizontalAlignment = HorizontalAlignment.Center; equis.VerticalAlignment = VerticalAlignment.Center;
        cerrar.Child = equis;
        cerrar.MouseLeftButtonUp += delegate(object o, MouseButtonEventArgs e) { e.Handled = true; Extras.Descartar(clave); Cerrar(); };
        capas.Children.Add(cerrar);

        placa = new Border { Child = capas, Margin = new Thickness(M, M / 2, M, M / 2), Cursor = Cursors.Hand };
        Content = placa;

        reloj.Tick += delegate { if (!IsMouseOver && (respuesta == null || !respuesta.IsKeyboardFocused)) Cerrar(); };
        MouseEnter += delegate { reloj.Stop(); cerrar.BeginAnimation(OpacityProperty, new DoubleAnimation(1, TimeSpan.FromMilliseconds(140))); Gelatina(placa, 1.035); };
        MouseLeave += delegate { cerrar.BeginAnimation(OpacityProperty, new DoubleAnimation(0, TimeSpan.FromMilliseconds(200))); if (respuesta == null || !respuesta.IsKeyboardFocused) reloj.Start(); };
        MouseLeftButtonUp += delegate { if (respuesta != null) { Activate(); respuesta.Focus(); } };
        MouseRightButtonUp += delegate { Cerrar(); };
        Opacity = 0;
        Loaded += delegate { Dispatcher.BeginInvoke(new Action(delegate { Fotografiar(); Entrar(); }), DispatcherPriority.ContextIdle); }; // ya ubicado en su lugar
    }

    static ControlTemplate Redondo(Type tipo, double r)
    {
        FrameworkElementFactory f = new FrameworkElementFactory(typeof(Border));
        f.SetValue(Border.CornerRadiusProperty, new CornerRadius(r));
        f.SetValue(Border.BackgroundProperty, new TemplateBindingExtension(Control.BackgroundProperty));
        f.SetValue(Border.PaddingProperty, new TemplateBindingExtension(Control.PaddingProperty));
        FrameworkElementFactory c = new FrameworkElementFactory(tipo == typeof(TextBox) ? typeof(ScrollViewer) : typeof(ContentPresenter));
        if (tipo == typeof(TextBox)) c.Name = "PART_ContentHost";
        else { c.SetValue(HorizontalAlignmentProperty, HorizontalAlignment.Center); c.SetValue(VerticalAlignmentProperty, VerticalAlignment.Center); }
        f.AppendChild(c);
        return new ControlTemplate(tipo) { VisualTree = f };
    }

    Button Boton(string t)
    {
        Button b = new Button { Content = t, FontSize = 13.5, FontFamily = Letra, Padding = new Thickness(16, 7, 16, 7), Cursor = Cursors.Hand, BorderThickness = new Thickness(0), Foreground = Brushes.White, FontWeight = FontWeights.SemiBold,
            Background = new LinearGradientBrush(System.Windows.Media.Color.FromRgb(91, 140, 255), System.Windows.Media.Color.FromRgb(122, 82, 220), 45) };
        b.Template = Redondo(typeof(Button), 16);
        return b;
    }

    /// <summary>Saca una foto de lo que hay detrás y la desenfoca. Si no puede, queda el tinte oscuro.</summary>
    void Fotografiar() { Vidrio(this, placa, vidrio); Opacity = 1; }

    /// <summary>Lo usan también el reproductor. La ventana tiene que estar invisible para no salir en la foto.</summary>
    public static void Vidrio(Window v, FrameworkElement placa, ImageBrush vidrio)
    {
        try
        {
            Point p = placa.PointToScreen(new Point(0, 0));
            double e = PresentationSource.FromVisual(v).CompositionTarget.TransformToDevice.M11;
            int w = Math.Max(8, (int)(placa.ActualWidth * e)), h = Math.Max(8, (int)(placa.ActualHeight * e)), cw = Math.Max(8, w / 7), ch = Math.Max(8, h / 7);
            using (var grande = new System.Drawing.Bitmap(w, h))
            using (var chica = new System.Drawing.Bitmap(cw, ch, System.Drawing.Imaging.PixelFormat.Format32bppArgb))
            {
                using (var gr = System.Drawing.Graphics.FromImage(grande)) gr.CopyFromScreen((int)p.X, (int)p.Y, 0, 0, grande.Size);
                using (var gr = System.Drawing.Graphics.FromImage(chica)) { gr.InterpolationMode = System.Drawing.Drawing2D.InterpolationMode.HighQualityBilinear; gr.DrawImage(grande, 0, 0, cw, ch); }
                var d = chica.LockBits(new System.Drawing.Rectangle(0, 0, cw, ch), System.Drawing.Imaging.ImageLockMode.ReadOnly, chica.PixelFormat);
                byte[] px = new byte[cw * ch * 4];
                Marshal.Copy(d.Scan0, px, 0, px.Length);
                chica.UnlockBits(d);
                for (int k = 0; k < 3; k++) { px = Difuminar(px, cw, ch, 4, true); px = Difuminar(px, cw, ch, 4, false); }
                for (int i = 0; i < px.Length; i += 4) // más color, como en iOS
                {
                    double gris = px[i] * .11 + px[i + 1] * .59 + px[i + 2] * .3;
                    for (int c = 0; c < 3; c++) px[i + c] = (byte)Math.Max(0, Math.Min(255, gris + (px[i + c] - gris) * 1.7));
                    px[i + 3] = 255;
                }
                BitmapSource b = BitmapSource.Create(cw, ch, 96, 96, PixelFormats.Bgra32, null, px, cw * 4);
                b.Freeze();
                vidrio.ImageSource = b;
                vidrio.Viewport = new Rect(0, 0, placa.ActualWidth, placa.ActualHeight);
            }
        }
        catch (Exception) { }
    }

    static byte[] Difuminar(byte[] p, int w, int h, int r, bool horizontal)
    {
        byte[] o = new byte[p.Length];
        int largo = horizontal ? w : h, filas = horizontal ? h : w, paso = horizontal ? 4 : w * 4, salto = horizontal ? w * 4 : 4;
        for (int y = 0; y < filas; y++) for (int c = 0; c < 4; c++)
        {
            int ini = y * salto + c, suma = 0;
            for (int k = -r; k <= r; k++) suma += p[ini + Math.Max(0, Math.Min(largo - 1, k)) * paso];
            for (int x = 0; x < largo; x++) { o[ini + x * paso] = (byte)(suma / (2 * r + 1)); suma += p[ini + Math.Min(largo - 1, x + r + 1) * paso] - p[ini + Math.Max(0, x - r) * paso]; }
        }
        return o;
    }

    /// <summary>Entra desde la derecha con rebote de gelatina.</summary>
    void Entrar()
    {
        TranslateTransform corre = new TranslateTransform(Ancho * .6, 0);
        ScaleTransform escala = new ScaleTransform(1, 1);
        TransformGroup tg = new TransformGroup();
        tg.Children.Add(escala);
        tg.Children.Add(corre);
        placa.RenderTransform = tg;
        placa.RenderTransformOrigin = new Point(1, .5);
        corre.BeginAnimation(TranslateTransform.XProperty, new DoubleAnimation(Ancho * .6, 0, TimeSpan.FromMilliseconds(620)) { EasingFunction = new ElasticEase { Oscillations = 1, Springiness = 6, EasingMode = EasingMode.EaseOut } });
        placa.BeginAnimation(OpacityProperty, new DoubleAnimation(0, 1, TimeSpan.FromMilliseconds(220)));
        escala.BeginAnimation(ScaleTransform.ScaleXProperty, new DoubleAnimation(.35, 1, TimeSpan.FromMilliseconds(850)) { EasingFunction = new ElasticEase { Oscillations = 3, Springiness = 4 } });
        escala.BeginAnimation(ScaleTransform.ScaleYProperty, new DoubleAnimation(1.65, 1, TimeSpan.FromMilliseconds(950)) { EasingFunction = new ElasticEase { Oscillations = 4, Springiness = 4 } });
    }

    static void Gelatina(FrameworkElement e, double desde)
    {
        if (!(e.RenderTransform is TransformGroup)) return;
        ScaleTransform s = (ScaleTransform)((TransformGroup)e.RenderTransform).Children[0];
        s.BeginAnimation(ScaleTransform.ScaleXProperty, new DoubleAnimation(desde, 1, TimeSpan.FromMilliseconds(850)) { EasingFunction = new ElasticEase { Oscillations = 3, Springiness = 4 } });
        s.BeginAnimation(ScaleTransform.ScaleYProperty, new DoubleAnimation(2 - desde, 1, TimeSpan.FromMilliseconds(950)) { EasingFunction = new ElasticEase { Oscillations = 4, Springiness = 4 } });
    }

    public static void Mostrar(string clave, string app, string titulo, string texto, bool responde)
    {
        Quitar(clave); // la misma notificación, actualizada
        Cartel c = new Cartel(clave, app, titulo, texto, responde);
        todos.Add(c);
        while (todos.Count > 4) todos[0].Cerrar();
        c.Left = -10000; // se acomoda antes de verse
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

    bool cerrando;
    void Cerrar()
    {
        if (cerrando) return;
        cerrando = true;
        reloj.Stop();
        todos.Remove(this);
        Acomodar();
        TranslateTransform corre = placa.RenderTransform is TransformGroup ? (TranslateTransform)((TransformGroup)placa.RenderTransform).Children[1] : null;
        DoubleAnimation sale = new DoubleAnimation(0, TimeSpan.FromMilliseconds(220));
        sale.Completed += delegate { Close(); };
        if (corre != null) corre.BeginAnimation(TranslateTransform.XProperty, new DoubleAnimation(Ancho * .7, TimeSpan.FromMilliseconds(260)) { EasingFunction = new CubicEase { EasingMode = EasingMode.EaseIn } });
        placa.BeginAnimation(OpacityProperty, sale);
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
            c.Left = r.Right - c.Width + M - 14;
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
                        BitmapImage f = new BitmapImage();
                        try
                        {
                            f.BeginInit();
                            f.CacheOption = BitmapCacheOption.OnLoad;
                            f.StreamSource = new MemoryStream(b);
                            f.EndInit();
                            f.Freeze();
                        }
                        catch (Exception) { continue; } // un cuadro roto se saltea
                        pintando = true;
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

/// <summary>La música del celular en la PC, como el reproductor de iOS: vidrio, tapa grande, barra fina con los tiempos y controles grandes.</summary>
class Reproductor : Window
{
    static Reproductor uno;
    readonly Image tapa = new Image { Width = 58, Height = 58, Stretch = Stretch.UniformToFill };
    readonly TextBlock titulo, artista, origen, va, falta;
    readonly Border lleno, pista, placa, cerrar;
    readonly ImageBrush vidrio = new ImageBrush { ViewportUnits = BrushMappingMode.Absolute, Stretch = Stretch.Fill, TileMode = TileMode.FlipXY };
    readonly Button play;
    readonly DispatcherTimer reloj = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(500) }, chau = new DispatcherTimer { Interval = TimeSpan.FromSeconds(10) };
    bool suena, movida;
    string cerradoEn; // la canción con la que lo cerraste: no vuelve hasta que cambie
    double pos, dur, ritmo;
    DateTime desde;
    const string Iconos = "Segoe Fluent Icons, Segoe MDL2 Assets";

    static SolidColorBrush B(byte a, byte r, byte g, byte b) { return new SolidColorBrush(System.Windows.Media.Color.FromArgb(a, r, g, b)); }
    static TextBlock T(double s, Brush c, FontWeight p) { return new TextBlock { FontSize = s, Foreground = c, FontWeight = p, TextTrimming = TextTrimming.CharacterEllipsis }; }

    Reproductor()
    {
        Width = 380; SizeToContent = SizeToContent.Height; WindowStyle = WindowStyle.None; AllowsTransparency = true; Background = Brushes.Transparent;
        Topmost = true; ShowInTaskbar = false; ShowActivated = false; ResizeMode = ResizeMode.NoResize; Foreground = Brushes.White; UseLayoutRounding = true;
        FontFamily = new FontFamily("Segoe UI Variable Text, Segoe UI");
        Title = "Música del celular";

        titulo = T(15, Brushes.White, FontWeights.SemiBold);
        artista = T(13, B(190, 255, 255, 255), FontWeights.Normal);
        origen = T(11.5, B(150, 255, 255, 255), FontWeights.Normal);
        origen.Margin = new Thickness(0, 2, 0, 0);
        StackPanel texto = new StackPanel { VerticalAlignment = VerticalAlignment.Center, Margin = new Thickness(13, 0, 0, 0) };
        texto.Children.Add(titulo);
        texto.Children.Add(artista);
        texto.Children.Add(origen);
        Border marco = new Border { Width = 58, Height = 58, CornerRadius = new CornerRadius(13), Child = tapa, Background = B(255, 58, 56, 66),
            Effect = new System.Windows.Media.Effects.DropShadowEffect { BlurRadius = 14, ShadowDepth = 3, Direction = 270, Opacity = .35, Color = Colors.Black } };
        tapa.Clip = new RectangleGeometry(new Rect(0, 0, 58, 58), 13, 13);
        DockPanel arriba = new DockPanel();
        DockPanel.SetDock(marco, Dock.Left);
        arriba.Children.Add(marco);
        arriba.Children.Add(texto);

        // barra fina con lo que pasó y lo que falta, como en iOS
        lleno = new Border { CornerRadius = new CornerRadius(2), Background = B(235, 255, 255, 255), HorizontalAlignment = HorizontalAlignment.Left, Width = 0 };
        pista = new Border { Height = 4, CornerRadius = new CornerRadius(2), Background = B(60, 255, 255, 255), Child = lleno, Margin = new Thickness(0, 14, 0, 0) };
        va = T(11, B(150, 255, 255, 255), FontWeights.Normal);
        falta = T(11, B(150, 255, 255, 255), FontWeights.Normal);
        DockPanel tiempos = new DockPanel { Margin = new Thickness(0, 4, 0, 0) };
        DockPanel.SetDock(falta, Dock.Right);
        tiempos.Children.Add(falta);
        tiempos.Children.Add(va);

        Grid botones = new Grid { Margin = new Thickness(0, 2, 0, 0) };
        for (int i = 0; i < 3; i++) botones.ColumnDefinitions.Add(new ColumnDefinition());
        Button antes = Boton(Antes, "Anterior", 22, delegate { Extras.Orden("antes"); });
        play = Boton(Pausa, "Pausar", 30, delegate { Extras.Orden(suena ? "pausa" : "play"); });
        Button sigue = Boton(Sigue, "Siguiente", 22, delegate { Extras.Orden("sigue"); });
        Grid.SetColumn(play, 1); Grid.SetColumn(sigue, 2);
        botones.Children.Add(antes); botones.Children.Add(play); botones.Children.Add(sigue);

        StackPanel todo = new StackPanel();
        todo.Children.Add(arriba);
        todo.Children.Add(pista);
        todo.Children.Add(tiempos);
        todo.Children.Add(botones);

        LinearGradientBrush tinte = new LinearGradientBrush { StartPoint = new Point(0, 0), EndPoint = new Point(.35, 1) };
        tinte.GradientStops.Add(new GradientStop(System.Windows.Media.Color.FromArgb(174, 62, 62, 74), 0));
        tinte.GradientStops.Add(new GradientStop(System.Windows.Media.Color.FromArgb(212, 24, 24, 30), 1));
        LinearGradientBrush borde = new LinearGradientBrush { StartPoint = new Point(0, 0), EndPoint = new Point(.6, 1) };
        borde.GradientStops.Add(new GradientStop(System.Windows.Media.Color.FromArgb(120, 255, 255, 255), 0));
        borde.GradientStops.Add(new GradientStop(System.Windows.Media.Color.FromArgb(22, 255, 255, 255), .45));
        borde.GradientStops.Add(new GradientStop(System.Windows.Media.Color.FromArgb(55, 255, 255, 255), 1));
        CornerRadius radio = new CornerRadius(28);
        Grid capas = new Grid();
        capas.Children.Add(new Border { CornerRadius = radio, Background = B(255, 28, 28, 34), Effect = new System.Windows.Media.Effects.DropShadowEffect { BlurRadius = 30, ShadowDepth = 9, Direction = 270, Opacity = .38, Color = Colors.Black } });
        capas.Children.Add(new Border { CornerRadius = radio, Background = vidrio });
        capas.Children.Add(new Border { CornerRadius = radio, Background = tinte, BorderBrush = borde, BorderThickness = new Thickness(1.2), Padding = new Thickness(16, 16, 16, 8), Child = todo });

        cerrar = new Border { Width = 22, Height = 22, CornerRadius = new CornerRadius(11), Background = B(230, 70, 70, 78), BorderBrush = B(60, 255, 255, 255), BorderThickness = new Thickness(1),
            HorizontalAlignment = HorizontalAlignment.Left, VerticalAlignment = VerticalAlignment.Top, Margin = new Thickness(-7, -7, 0, 0), Cursor = Cursors.Hand, Opacity = 0, ToolTip = "Ocultar" };
        TextBlock equis = new TextBlock { Text = "✕", FontSize = 10, FontWeight = FontWeights.SemiBold, HorizontalAlignment = HorizontalAlignment.Center, VerticalAlignment = VerticalAlignment.Center };
        cerrar.Child = equis;
        cerrar.MouseLeftButtonUp += delegate(object o, MouseButtonEventArgs e) { e.Handled = true; cerradoEn = titulo.Text + "\n" + artista.Text; reloj.Stop(); Hide(); };
        cerrar.MouseLeftButtonDown += delegate(object o, MouseButtonEventArgs e) { e.Handled = true; }; // no arrastra la ventana
        capas.Children.Add(cerrar);
        placa = new Border { Child = capas, Margin = new Thickness(10) };
        Content = placa;

        MouseEnter += delegate { cerrar.BeginAnimation(OpacityProperty, new System.Windows.Media.Animation.DoubleAnimation(1, TimeSpan.FromMilliseconds(140))); };
        MouseLeave += delegate { cerrar.BeginAnimation(OpacityProperty, new System.Windows.Media.Animation.DoubleAnimation(0, TimeSpan.FromMilliseconds(200))); };
        MouseLeftButtonDown += delegate { try { DragMove(); movida = true; Opacity = 0; DispatcherTimer t = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(80) }; t.Tick += delegate { t.Stop(); Cartel.Vidrio(this, placa, vidrio); Opacity = 1; }; t.Start(); } catch (InvalidOperationException) { } };
        reloj.Tick += delegate { Avanzar(); };
        chau.Tick += delegate { chau.Stop(); if (!suena && !IsMouseOver) Hide(); };
    }

    // figuras rellenas, como los controles de iOS (en una caja de 24 x 24)
    const string Pausa = "M6,4 H10 V20 H6 Z M14,4 H18 V20 H14 Z", Toca = "M7,3.5 L20,12 L7,20.5 Z", Antes = "M12,12 L22,5 V19 Z M2,12 L12,5 V19 Z", Sigue = "M12,12 L2,5 V19 Z M22,12 L12,5 V19 Z";

    static System.Windows.Shapes.Path Figura(string d, double tam) { return new System.Windows.Shapes.Path { Data = Geometry.Parse(d), Fill = Brushes.White, Width = tam, Height = tam, Stretch = Stretch.Uniform, StrokeLineJoin = PenLineJoin.Round, Stroke = Brushes.White, StrokeThickness = 1.5 }; }

    Button Boton(string glifo, string nombre, double tam, Action a)
    {
        Button b = new Button { Content = Figura(glifo, tam), Height = 48, Cursor = Cursors.Hand, Foreground = Brushes.White, Background = Brushes.Transparent, BorderThickness = new Thickness(0), ToolTip = nombre, HorizontalAlignment = HorizontalAlignment.Center, Width = 64, Focusable = false, FocusVisualStyle = null };
        System.Windows.Automation.AutomationProperties.SetName(b, nombre);
        FrameworkElementFactory f = new FrameworkElementFactory(typeof(Border));
        f.SetValue(Border.CornerRadiusProperty, new CornerRadius(24));
        f.SetValue(Border.BackgroundProperty, new TemplateBindingExtension(BackgroundProperty));
        FrameworkElementFactory c = new FrameworkElementFactory(typeof(ContentPresenter));
        c.SetValue(HorizontalAlignmentProperty, HorizontalAlignment.Center);
        c.SetValue(VerticalAlignmentProperty, VerticalAlignment.Center);
        f.AppendChild(c);
        b.Template = new ControlTemplate(typeof(Button)) { VisualTree = f };
        ScaleTransform s = new ScaleTransform(1, 1);
        b.RenderTransform = s; b.RenderTransformOrigin = new Point(.5, .5);
        b.MouseEnter += delegate { b.Background = B(30, 255, 255, 255); };
        b.MouseLeave += delegate { b.Background = Brushes.Transparent; };
        b.PreviewMouseLeftButtonDown += delegate(object o, MouseButtonEventArgs e) { e.Handled = false; s.ScaleX = s.ScaleY = .88; };
        b.PreviewMouseLeftButtonUp += delegate
        {
            var x = new System.Windows.Media.Animation.DoubleAnimation(.88, 1, TimeSpan.FromMilliseconds(420)) { EasingFunction = new System.Windows.Media.Animation.ElasticEase { Oscillations = 2, Springiness = 5 } };
            s.BeginAnimation(ScaleTransform.ScaleXProperty, x); s.BeginAnimation(ScaleTransform.ScaleYProperty, x);
        };
        b.Click += delegate { a(); };
        b.MouseLeftButtonDown += delegate(object o, MouseButtonEventArgs e) { e.Handled = true; }; // no arrastra la ventana
        return b;
    }

    static string Reloj(double ms) { int s = (int)Math.Max(0, ms / 1000); return s / 60 + ":" + (s % 60).ToString("00"); }

    void Avanzar()
    {
        double ya = pos + (suena ? (DateTime.UtcNow - desde).TotalMilliseconds * (ritmo <= 0 ? 1 : ritmo) : 0);
        double p = dur > 0 ? Math.Max(0, Math.Min(1, ya / dur)) : 0;
        lleno.Width = Math.Max(0, pista.ActualWidth * p);
        va.Text = dur > 0 ? Reloj(Math.Min(ya, dur)) : "";
        falta.Text = dur > 0 ? "-" + Reloj(dur - Math.Min(ya, dur)) : "";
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
        if (r.cerradoEn != null) { if (r.cerradoEn == titulo + "\n" + artista) return; r.cerradoEn = null; } // otra canción: vuelve
        r.titulo.Text = titulo;
        r.artista.Text = artista;
        r.origen.Text = (app == "" ? "" : app + " · ") + (equipo == "" ? "celular" : equipo);
        r.suena = suena;
        r.pos = pos; r.dur = dur; r.ritmo = ritmo; r.desde = DateTime.UtcNow;
        r.play.Content = Figura(suena ? Pausa : Toca, 30);
        r.play.ToolTip = suena ? "Pausar" : "Reproducir";
        r.Avanzar();
        if (suena)
        {
            r.chau.Stop();
            r.reloj.Start();
            if (!r.IsVisible)
            {
                r.Opacity = 0;
                r.Show();
                if (!r.movida) { Rect w = SystemParameters.WorkArea; r.UpdateLayout(); r.Left = w.Left + 4; r.Top = w.Bottom - (r.ActualHeight > 0 ? r.ActualHeight : 180) - 4; }
                r.Dispatcher.BeginInvoke(new Action(delegate { Cartel.Vidrio(r, r.placa, r.vidrio); r.Opacity = 1; r.Avanzar(); }), DispatcherPriority.ContextIdle);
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
