import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.Semaphore;

// CERINTA: Tot codul intr-un singur fisier.
// Clasa principala care contine Main-ul si lanseaza fie Serverul, fie Clientul.
public class ChatProiect {

    public static void main(String[] args) {
        // Selector simplu la pornire
        Object[] options = {"Porneste Server", "Porneste Client"};
        int n = JOptionPane.showOptionDialog(null,
                "Cum vrei sa rulezi aplicatia?",
                "Proiect Java - Chat",
                JOptionPane.YES_NO_OPTION,
                JOptionPane.QUESTION_MESSAGE,
                null,
                options,
                options[0]);

        if (n == 0) {
            new ChatServer().startServer();
        } else if (n == 1) {
            new ChatClient().startClient();
        }
    }
}

// -------------------------------------------------------------------------
// CERINTA: Serializare
// Obiectul care circula prin retea. Implementeaza Serializable.
// [Document 2_Serial.docx] - Transferam obiecte, nu doar text simplu.
// -------------------------------------------------------------------------
class Mesaj implements Serializable {
    private String expeditor;
    private String text;

    public Mesaj(String expeditor, String text) {
        this.expeditor = expeditor;
        this.text = text;
    }

    public String toString() {
        return "[" + expeditor + "]: " + text;
    }
}

// -------------------------------------------------------------------------
// CERINTA: Arhitectura Client-Server, Socket-uri, Programare Concurenta
// -------------------------------------------------------------------------
class ChatServer {
    private static final int PORT = 5000;
    // Lista de output-uri pentru a trimite mesaje la toti clientii
    private ArrayList<ObjectOutputStream> clientiConectati = new ArrayList<>();
    
    // CERINTA: Semafoare [Document Semafoare.docx]
    // Limitam numarul de clienti care pot vorbi simultan la 3 (pentru demo).
    private Semaphore limitaClienti = new Semaphore(3);

    public void startServer() {
        System.out.println("Serverul a pornit pe portul " + PORT);
        System.out.println("Asteptare conexiuni (Maxim 3 simultan)...");

        try (ServerSocket serverSocket = new ServerSocket(PORT)) { // CERINTA: Socket server
            while (true) {
                // CERINTA: Semafoare - acquire()
                // Daca sunt deja 3 clienti, al 4-lea va astepta aici pana se elibereaza un loc.
                limitaClienti.acquire(); 
                
                Socket socketClient = serverSocket.accept(); // Blocant pana vine un client
                System.out.println("S-a conectat un client nou.");

                // CERINTA: Fluxuri de iesire (ObjectOutputStream)
                ObjectOutputStream out = new ObjectOutputStream(socketClient.getOutputStream());
                adaugaClient(out);

                // CERINTA: Fire de executie (Threads)
                // Lansam un fir separat pentru a asculta acest client
                ClientHandler handler = new ClientHandler(socketClient, this, out);
                handler.start();
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    // CERINTA: Monitoare (Synchronized) [Document Monitoare.docx]
    // Avem nevoie de sincronizare pentru ca mai multe fire (clienti) pot incerca
    // sa adauge in lista sau sa faca broadcast simultan.
    public synchronized void adaugaClient(ObjectOutputStream out) {
        clientiConectati.add(out);
    }

    public synchronized void eliminaClient(ObjectOutputStream out) {
        clientiConectati.remove(out);
        // Eliberam permisul in semafor cand un client pleaca
        limitaClienti.release();
        System.out.println("Un client s-a deconectat. Locuri libere: " + limitaClienti.availablePermits());
    }

    // Metoda synchronized pentru a evita interferenta mesajelor
    public synchronized void broadcast(Mesaj m) {
        for (ObjectOutputStream out : clientiConectati) {
            try {
                out.writeObject(m);
                out.flush();
            } catch (IOException e) {
                // Client deconectat brusc, va fi scos de thread-ul lui
            }
        }
    }
}

// -------------------------------------------------------------------------
// Thread care gestioneaza un singur client pe Server
// -------------------------------------------------------------------------
class ClientHandler extends Thread {
    private Socket socket;
    private ChatServer server;
    private ObjectOutputStream outStream; // Referinta pentru a-l putea scoate din lista

    public ClientHandler(Socket socket, ChatServer server, ObjectOutputStream out) {
        this.socket = socket;
        this.server = server;
        this.outStream = out;
    }

    @Override
    public void run() {
        try {
            // CERINTA: Fluxuri de intrare (ObjectInputStream)
            ObjectInputStream in = new ObjectInputStream(socket.getInputStream());
            
            while (true) {
                try {
                    // Citim obiectul Mesaj
                    Mesaj mesajPrimit = (Mesaj) in.readObject();
                    // Il trimitem la toti
                    server.broadcast(mesajPrimit);
                } catch (EOFException | SocketException e) {
                    break; // Clientul a inchis conexiunea
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        } finally {
            server.eliminaClient(outStream);
            try { socket.close(); } catch (IOException e) {}
        }
    }
}

// -------------------------------------------------------------------------
// CERINTA: Interfata Grafica (Swing) si Client
// -------------------------------------------------------------------------
class ChatClient extends JFrame {
    private JTextArea zonaChat;
    private JTextField campMesaj;
    private ObjectOutputStream out;
    private ObjectInputStream in;
    private String numeUtilizator;

    public void startClient() {
        // Configurare GUI
        numeUtilizator = JOptionPane.showInputDialog(null, "Alege un nume de utilizator:");
        if (numeUtilizator == null || numeUtilizator.trim().isEmpty()) numeUtilizator = "Anonim";

        setTitle("Chat: " + numeUtilizator);
        setSize(400, 500);
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setLayout(new BorderLayout());

        zonaChat = new JTextArea();
        zonaChat.setEditable(false);
        add(new JScrollPane(zonaChat), BorderLayout.CENTER);

        JPanel panelJos = new JPanel(new BorderLayout());
        campMesaj = new JTextField();
        JButton butonTrimite = new JButton("Trimite");
        
        panelJos.add(campMesaj, BorderLayout.CENTER);
        panelJos.add(butonTrimite, BorderLayout.EAST);
        add(panelJos, BorderLayout.SOUTH);

        // CERINTA: Evenimente (ActionListener)
        ActionListener trimiteActiune = new ActionListener() {
            @Override
            public void actionPerformed(ActionEvent e) {
                trimiteMesaj();
            }
        };

        butonTrimite.addActionListener(trimiteActiune);
        campMesaj.addActionListener(trimiteActiune); // Trimite si la Enter

        setVisible(true);

        // Conectare la server
        conectarLaServer();
    }

    private void conectarLaServer() {
        try {
            // Se conecteaza la localhost (acelasi PC)
            Socket socket = new Socket("127.0.0.1", 5000);
            
            // Initializare fluxuri
            // Important: La ObjectStreams, intai facem flush la output inainte de a crea input
            out = new ObjectOutputStream(socket.getOutputStream());
            out.flush();
            in = new ObjectInputStream(socket.getInputStream());

            // Mesaj de bun venit
            out.writeObject(new Mesaj("System", numeUtilizator + " s-a conectat!"));

            // CERINTA: Fire de executie - Thread pentru a asculta mesajele de la server
            // Trebuie sa fie pe alt fir pentru a nu bloca interfata grafica
            Thread readerThread = new Thread(() -> {
                try {
                    while (true) {
                        Mesaj m = (Mesaj) in.readObject();
                        SwingUtilities.invokeLater(() -> zonaChat.append(m.toString() + "\n"));
                    }
                } catch (Exception e) {
                    zonaChat.append("Conexiune intrerupta cu serverul.\n");
                }
            });
            readerThread.start();

        } catch (IOException e) {
            JOptionPane.showMessageDialog(this, "Nu ma pot conecta la server! Verifica daca serverul este pornit.");
            System.exit(0);
        }
    }

    private void trimiteMesaj() {
        String text = campMesaj.getText();
        if (!text.isEmpty()) {
            try {
                Mesaj m = new Mesaj(numeUtilizator, text);
                out.writeObject(m);
                out.flush();
                campMesaj.setText("");
            } catch (IOException e) {
                zonaChat.append("Eroare la trimiterea mesajului.\n");
            }
        }
    }
}
