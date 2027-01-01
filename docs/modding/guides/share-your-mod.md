# Share your mod

Your mod works and you want other people to play it. Send it to us and we check it,
try it in the game and put it on the Marketplace, where players can find it in
**Mods → Discover**.

You need a free GitHub account. We only see your public username and account number,
which is how we know an update really comes from you.

## Send it

1. Open [openggf.com/mods/submit](https://openggf.com/mods/submit/) and choose
   **Sign in with GitHub**.
2. Drop your mod on the page, or choose **Choose a file** or **Choose a folder**.
3. Check what the page read from it. Your mod's name, version and game come from
   `openggf-mod.yaml`, so you don't type them again.
4. Say who made the art, music and sound. If some of it isn't yours, say who made it
   and how you know you can use it. Only our reviewers see this.
5. Add up to three screenshots if you like. Any size is fine.
6. Tick the box and choose **Send my mod**.

## What to choose

**Your whole project folder is fine**, and so is a zip of it. The page finds the mod
inside and leaves out build output, ROMs and other files we don't need. Those stay on
your computer.

| Your mod | What to choose |
| --- | --- |
| Music, reskin or campaign without Java | The JAR you built, or a zip or folder with the finished mod in it |
| Anything with Java code | The project folder after you've built it. We need your code and the JAR, and the page finds both |

If your JAR is somewhere else, choose the project first. The page asks for the JAR and
keeps the project. [Build your project](../getting-started.md#verify-and-share) again
first if you've changed anything, so that the two match.

## If the page finds a problem

It names the line in `openggf-mod.yaml` and says what to write. Nothing has been sent
yet, so fix it and choose your mod again.

We also check the mod after you send it. If that finds something, **Your submissions**
shows **Needs a fix** with the reason. Choose **Send a new file** there and we keep
your other answers.

## What happens next

**Your submissions** on the same page shows where your mod is. A person tries every
mod before it goes out. If we need to ask you something, you'll see it there too.

For a mod with Java code, we read the source, build the mod from it ourselves and
publish that build. **Your code stays private** unless you choose an open licence.
Music and art stay yours too, whatever you choose.

## Send an update

Raise `version` in `openggf-mod.yaml`, for example from `1.0.0` to `1.0.1`. Build the
mod, then send it the same way from the same GitHub account. We keep your credits and
pictures, so you only add what's new. Keep the `id` the same.

## What we can't take

- Copyrighted work you don't have permission to share, including ROMs and game files
- Someone else's mod without their permission
- Anything NSFW
- Mods that aren't finished. Small is fine, but it should work from start to end

The [full list](https://openggf.com/mods/submit/#rules) is on the submission page. Not
sure if your mod is ready? [Test it first](../testing.md).
