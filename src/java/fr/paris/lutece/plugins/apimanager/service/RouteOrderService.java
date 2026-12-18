/*
 * Copyright (c) 2002-2026, City of Paris
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions
 * are met:
 *
 *  1. Redistributions of source code must retain the above copyright notice
 *     and the following disclaimer.
 *
 *  2. Redistributions in binary form must reproduce the above copyright notice
 *     and the following disclaimer in the documentation and/or other materials
 *     provided with the distribution.
 *
 *  3. Neither the name of 'Mairie de Paris' nor 'Lutece' nor the names of its
 *     contributors may be used to endorse or promote products derived from
 *     this software without specific prior written permission.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE
 * ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDERS OR CONTRIBUTORS BE
 * LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR
 * CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF
 * SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS
 * INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN
 * CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE)
 * ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE
 * POSSIBILITY OF SUCH DAMAGE.
 *
 * License 1.0
 */
package fr.paris.lutece.plugins.apimanager.service;

import fr.paris.lutece.plugins.apimanager.business.api.Api;
import fr.paris.lutece.plugins.apimanager.business.history.HistoryTypeEnum;
import fr.paris.lutece.plugins.apimanager.business.resource.Resource;
import fr.paris.lutece.plugins.apimanager.business.resource.ResourceHeaderMatching;
import fr.paris.lutece.plugins.apimanager.business.resource.ResourceHome;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;
import java.util.stream.Collectors;

/**
 * Order of the gateway routes of an environment.
 * <p>
 * Meecrogate tests the routes one after the other and applies the first one that matches the request. With the same priority, the
 * order of the routes is not the order of the file numbers: it depends on the internal map of the gateway and on its reloads (a
 * route added or changed while the gateway runs goes after the others). Each route is therefore generated with a priority (smaller
 * first), written in {@code priority} (order when the files are loaded) and {@code databaseOrder} (order kept when the gateway
 * reloads its routes). A route file is bound by Java field names: {@code databaseOrder}, not its JSON-B name {@code $databaseOrder}.
 * <p>
 * The priority of a route is computed from its matcher, the most specific routes first, unless it was set on the route order page
 * (stored in {@link Resource#getPriority()}).
 */
public final class RouteOrderService
{
    /** Matcher types of a resource */
    public static final String MATCHER_EXACT = "EXACT";
    public static final String MATCHER_STARTS_WITH = "STARTS_WITH";
    public static final String MATCHER_REGEX = "REGEX";

    // EXACT routes in ]0, 100000], STARTS_WITH and REGEX routes in ]100000, 300000]: the scales never overlap, and two different
    // computed priorities are at least 10 apart (only 1 to 4 apart when they differ by their number of methods alone), so a route
    // can be placed between two others without moving them
    private static final int BASE_EXACT = 100_000;
    private static final int BASE_PREFIX = 300_000;
    private static final int MAX_LENGTH = 999;
    private static final int MAX_EXTRA_MATCHERS = 9;
    private static final int STEP = 10;

    // regular expression characters: the literal prefix of a REGEX path stops at the first one
    private static final String REGEX_CHARACTERS = ".[]{}()*+?^$|\\";

    private static final RouteOrderService INSTANCE = new RouteOrderService( );

    private RouteOrderService( )
    {
    }

    /**
     * @return the instance of the service
     */
    public static RouteOrderService getInstance( )
    {
        return INSTANCE;
    }

    /**
     * The path matched by the route of a resource, as the generator writes it.
     *
     * @param resource
     *            the resource
     * @return the path
     */
    public String getRoutePath( final Resource resource )
    {
        final Api api = resource.getApi( );
        final String path = ( api != null ? api.getPath( ) + "/" + api.getVersion( ) + "/" : "" ) + Objects.toString( resource.getPath( ), "" );
        return path.replace( "//", "/" );
    }

    /**
     * The priority computed from the matcher of a route: EXACT routes first, then STARTS_WITH and REGEX routes, the longest literal
     * path first, a REGEX before a STARTS_WITH with the same literal path, a route with more matchers (method, headers) before
     * the same route without them, and a route with fewer methods before the same route with more (GET before GET,POST: a single
     * method keeps the priority it had before several methods were possible).
     *
     * @param resource
     *            the resource
     * @return the computed priority, smaller first
     */
    public int getAutomaticPriority( final Resource resource )
    {
        final String matcherType = resource.getMatcherType( );
        final int verbs = resource.getVerbs( ).size( );
        final int extraMatchers = Math.min( MAX_EXTRA_MATCHERS,
                ( verbs > 0 ? 1 : 0 ) + ( resource.getHeaderMatchings( ) != null ? resource.getHeaderMatchings( ).size( ) : 0 ) );
        // within STEP: at most 4 (five methods), so it never reaches the priority of a route with one matcher less
        final int extraVerbs = Math.max( 0, verbs - 1 );
        final int length = Math.min( MAX_LENGTH, getLiteralPrefix( resource ).length( ) );
        if ( MATCHER_EXACT.equals( matcherType ) )
        {
            return BASE_EXACT - 100 * length - STEP * extraMatchers + extraVerbs;
        }
        return BASE_PREFIX - 200 * length - ( MATCHER_REGEX.equals( matcherType ) ? 100 : 0 ) - STEP * extraMatchers + extraVerbs;
    }

    /**
     * @param resource
     *            the resource
     * @return the priority the route is generated with: the one set on the route order page, or the computed one
     */
    public int getPriority( final Resource resource )
    {
        return resource.getPriority( ) != null ? resource.getPriority( ) : getAutomaticPriority( resource );
    }

    /**
     * The routes of an environment, in the order the gateway tests them, with the routes they may hide.
     *
     * @param resources
     *            the resources of the environment
     * @return the routes, in order
     */
    public List<RouteOrderEntry> getOrderedRoutes( final Collection<Resource> resources )
    {
        final List<RouteOrderEntry> routes = resources.stream( )
                .map( resource -> new RouteOrderEntry( resource, getRoutePath( resource ), getLiteralPrefix( resource ), getPriority( resource ),
                        getAutomaticPriority( resource ),
                        Objects.requireNonNullElse( resource.getHeaderMatchings( ), List.<ResourceHeaderMatching> of( ) ).stream( )
                                .map( RouteOrderService::headerKey ).collect( Collectors.toList( ) ) ) )
                // the uuid only makes the display stable: the gateway does not guarantee any order between equal priorities
                .sorted( Comparator.comparingInt( RouteOrderEntry::getPriority ).thenComparing( r -> r.getResource( ).getUuid( ) ) )
                .collect( Collectors.toList( ) );

        for ( int i = 0; i < routes.size( ); i++ )
        {
            routes.get( i ).setPosition( i + 1 );
        }
        for ( int j = 0; j < routes.size( ); j++ )
        {
            final RouteOrderEntry route = routes.get( j );
            for ( int i = 0; i < routes.size( ); i++ )
            {
                final RouteOrderEntry other = routes.get( i );
                if ( i == j || !sameMethod( other.getResource( ), route.getResource( ) ) )
                {
                    continue;
                }
                if ( other.getPriority( ) == route.getPriority( ) )
                {
                    if ( i < j && ( mayHide( other, route ) != Hiding.NONE || mayHide( route, other ) != Hiding.NONE ) )
                    {
                        route.getWarnings( ).add( new RouteWarning( RouteWarning.Type.SAME_PRIORITY, other ) );
                    }
                }
                else if ( i < j )
                {
                    final Hiding hiding = mayHide( other, route );
                    if ( hiding == Hiding.ALWAYS )
                    {
                        route.getWarnings( ).add( new RouteWarning( RouteWarning.Type.HIDDEN, other ) );
                    }
                    else if ( hiding == Hiding.MAYBE )
                    {
                        route.getWarnings( ).add( new RouteWarning( RouteWarning.Type.MAYBE_HIDDEN, other ) );
                    }
                }
            }
        }
        return routes;
    }

    /**
     * Gives the routes of an environment the order chosen on the route order page, while setting the priority of as few routes as
     * possible: the routes already in the right order keep their priority, computed or set, and the others are placed between them.
     *
     * @param resources
     *            the resources of the environment
     * @param orderedUuids
     *            the uuids of all these resources, in the chosen order
     * @param user
     *            the user
     * @return the uuids of the APIs whose routes changed
     * @throws IllegalArgumentException
     *             if the uuids are not exactly those of the resources
     */
    public Set<String> applyOrder( final Collection<Resource> resources, final List<String> orderedUuids, final String user )
    {
        final Map<String, Resource> byUuid = resources.stream( ).collect( Collectors.toMap( Resource::getUuid, Function.identity( ) ) );
        if ( orderedUuids.size( ) != byUuid.size( ) || !byUuid.keySet( ).equals( new HashSet<>( orderedUuids ) ) )
        {
            throw new IllegalArgumentException( "The routes of the environment changed meanwhile" );
        }
        final List<Resource> ordered = orderedUuids.stream( ).map( byUuid::get ).collect( Collectors.toList( ) );
        final int [ ] priorities = computePriorities( ordered );

        final Set<String> changedApis = new LinkedHashSet<>( );
        for ( int i = 0; i < ordered.size( ); i++ )
        {
            final Resource resource = ordered.get( i );
            if ( priorities [i] == getPriority( resource ) )
            {
                continue;
            }
            // back to the computed priority when it gives the chosen place, so that the route follows later changes of its path
            final Integer priority = priorities [i] == getAutomaticPriority( resource ) ? null : priorities [i];
            setPriority( resource, priority, user );
            if ( resource.getApi( ) != null )
            {
                changedApis.add( resource.getApi( ).getUuid( ) );
            }
        }
        return changedApis;
    }

    /**
     * Gives back to all the routes of an environment their computed priority.
     *
     * @param resources
     *            the resources of the environment
     * @param user
     *            the user
     * @return the uuids of the APIs whose routes changed
     */
    public Set<String> resetOrder( final Collection<Resource> resources, final String user )
    {
        final Set<String> changedApis = new LinkedHashSet<>( );
        for ( final Resource resource : resources )
        {
            if ( resource.getPriority( ) != null )
            {
                final boolean moved = resource.getPriority( ) != getAutomaticPriority( resource );
                setPriority( resource, null, user );
                if ( moved && resource.getApi( ) != null )
                {
                    changedApis.add( resource.getApi( ).getUuid( ) );
                }
            }
        }
        return changedApis;
    }

    /**
     * Priorities giving the routes the chosen order: the longest sequence of routes whose current priorities already increase keeps
     * them (routes with a computed priority preferred), and the other routes get priorities between those of their neighbours. When
     * two kept routes leave no room between them, the second one is moved too.
     */
    int [ ] computePriorities( final List<Resource> ordered )
    {
        final int size = ordered.size( );
        final int [ ] current = new int [ size];
        final int [ ] weight = new int [ size];
        for ( int i = 0; i < size; i++ )
        {
            current [i] = getPriority( ordered.get( i ) );
            // keeping a computed priority is worth more than keeping a set one
            weight [i] = ordered.get( i ).getPriority( ) == null ? 3 : 2;
        }

        // heaviest increasing subsequence, O(n²): a few hundred routes at most. Two routes with the same priority are in order when
        // the page shows them in that order (by uuid), so that saving does not move routes the user did not touch
        final int [ ] best = new int [ size];
        final int [ ] previous = new int [ size];
        int last = -1;
        for ( int i = 0; i < size; i++ )
        {
            best [i] = weight [i];
            previous [i] = -1;
            for ( int k = 0; k < i; k++ )
            {
                if ( inOrder( ordered, current, k, i ) && best [k] + weight [i] > best [i] )
                {
                    best [i] = best [k] + weight [i];
                    previous [i] = k;
                }
            }
            if ( last < 0 || best [i] > best [last] )
            {
                last = i;
            }
        }
        final boolean [ ] kept = new boolean [ size];
        for ( int i = last; i >= 0; i = previous [i] )
        {
            kept [i] = true;
        }

        final int [ ] result = new int [ size];
        int lower = 0;
        int i = 0;
        while ( i < size )
        {
            if ( kept [i] )
            {
                result [i] = current [i];
                lower = current [i];
                i++;
                continue;
            }
            // run of moved routes [i, next[, to place between lower and the next kept route that leaves enough room
            int next = i;
            while ( next < size && !kept [next] )
            {
                next++;
            }
            while ( next < size && current [next] - lower - 1 < next - i )
            {
                kept [next] = false;
                next++;
                while ( next < size && !kept [next] )
                {
                    next++;
                }
            }
            final int count = next - i;
            if ( next < size )
            {
                final int step = ( current [next] - lower ) / ( count + 1 );
                for ( int k = 0; k < count; k++ )
                {
                    result [i + k] = lower + step * ( k + 1 );
                }
            }
            else
            {
                for ( int k = 0; k < count; k++ )
                {
                    result [i + k] = lower + STEP * ( k + 1 );
                }
            }
            lower = result [next - 1];
            i = next;
        }
        return result;
    }

    private static boolean inOrder( final List<Resource> ordered, final int [ ] current, final int first, final int second )
    {
        return current [first] < current [second]
                || ( current [first] == current [second] && ordered.get( first ).getUuid( ).compareTo( ordered.get( second ).getUuid( ) ) < 0 );
    }

    private void setPriority( final Resource resource, final Integer priority, final String user )
    {
        ResourceHome.updatePriority( resource.getUuid( ), priority );
        resource.setPriority( priority );
        ResourceService.getInstance( ).addNewHistory( resource.getUuid( ), HistoryTypeEnum.UPDATE, user,
                "RESOURCE " + resource.getName( ) + " priority " + ( priority != null ? priority : "auto (" + getAutomaticPriority( resource ) + ")" ) );
    }

    /**
     * The literal part of the path of a route: the whole path, or for a REGEX the API part (its path and version, such as
     * {@code /luteceai/0.1/}, read as written even if the version holds a dot) followed by the resource path up to its first regular
     * expression character.
     */
    String getLiteralPrefix( final Resource resource )
    {
        final String path = getRoutePath( resource );
        if ( !MATCHER_REGEX.equals( resource.getMatcherType( ) ) )
        {
            return path;
        }
        final String resourcePath = Objects.toString( resource.getPath( ), "" );
        final int apiLength = path.length( ) - ( resourcePath.startsWith( "/" ) ? resourcePath.length( ) - 1 : resourcePath.length( ) );
        int end = Math.max( 0, apiLength );
        while ( end < path.length( ) && REGEX_CHARACTERS.indexOf( path.charAt( end ) ) < 0 )
        {
            end++;
        }
        return path.substring( 0, end );
    }

    // a request can match both routes by its method: they have one method at least in common, or one accepts any method
    private boolean sameMethod( final Resource first, final Resource second )
    {
        return first.hasCommonVerb( second );
    }

    enum Hiding
    {
        NONE,
        MAYBE,
        ALWAYS
    }

    /**
     * Whether a route tested first may take the requests of another one. Only the paths and the headers are compared: the method is
     * checked before.
     */
    Hiding mayHide( final RouteOrderEntry first, final RouteOrderEntry second )
    {
        final Resource firstResource = first.getResource( );
        final Resource secondResource = second.getResource( );
        if ( !headersIncluded( firstResource, secondResource ) )
        {
            // the first route needs a header the second one does not: some requests of the second one are not taken
            return Hiding.NONE;
        }
        final boolean secondIsRegex = MATCHER_REGEX.equals( secondResource.getMatcherType( ) );
        final String secondPath = secondIsRegex ? getLiteralPrefix( secondResource ) : second.getPath( );
        switch( Objects.toString( firstResource.getMatcherType( ), "" ) )
        {
            case MATCHER_EXACT:
                return MATCHER_EXACT.equals( secondResource.getMatcherType( ) ) && first.getPath( ).equals( second.getPath( ) ) ? Hiding.ALWAYS
                        : Hiding.NONE;
            case MATCHER_STARTS_WITH:
                if ( secondPath.startsWith( first.getPath( ) ) )
                {
                    return secondIsRegex ? Hiding.MAYBE : Hiding.ALWAYS;
                }
                return Hiding.NONE;
            case MATCHER_REGEX:
                try
                {
                    // Meecrogate searches the expression in the path (Pattern.asPredicate)
                    return Pattern.compile( first.getPath( ) ).matcher( secondPath ).find( ) ? Hiding.MAYBE : Hiding.NONE;
                }
                catch( final PatternSyntaxException e )
                {
                    return Hiding.NONE;
                }
            default:
                return Hiding.NONE;
        }
    }

    private boolean headersIncluded( final Resource first, final Resource second )
    {
        final List<ResourceHeaderMatching> firstHeaders = Objects.requireNonNullElse( first.getHeaderMatchings( ), List.of( ) );
        final Set<String> secondHeaders = Objects.requireNonNullElse( second.getHeaderMatchings( ), List.<ResourceHeaderMatching> of( ) ).stream( )
                .map( RouteOrderService::headerKey ).collect( Collectors.toSet( ) );
        return firstHeaders.stream( ).map( RouteOrderService::headerKey ).allMatch( secondHeaders::contains );
    }

    /**
     * The key comparing two header matchings: the page computes the same one to show the warnings while the order is changed.
     */
    static String headerKey( final ResourceHeaderMatching header )
    {
        return Objects.toString( header.getName( ), "" ).toLowerCase( ) + "|" + header.getType( ) + "|" + Objects.toString( header.getValue( ), "" );
    }

    /**
     * A route of the route order page.
     */
    public static final class RouteOrderEntry
    {
        private final Resource _resource;
        private final String _strPath;
        private final String _strLiteralPrefix;
        private final List<String> _headerKeys;
        private final int _nPriority;
        private final int _nAutomaticPriority;
        private final List<RouteWarning> _warnings = new ArrayList<>( );
        private int _nPosition;

        RouteOrderEntry( final Resource resource, final String strPath, final String strLiteralPrefix, final int nPriority,
                final int nAutomaticPriority, final List<String> headerKeys )
        {
            _resource = resource;
            _strPath = strPath;
            _strLiteralPrefix = strLiteralPrefix;
            _headerKeys = headerKeys;
            _nPriority = nPriority;
            _nAutomaticPriority = nAutomaticPriority;
        }

        public Resource getResource( )
        {
            return _resource;
        }

        public String getPath( )
        {
            return _strPath;
        }

        public int getPriority( )
        {
            return _nPriority;
        }

        /**
         * @return the literal part of the path: the whole path, or for a REGEX the part before the first regular expression character
         */
        public String getLiteralPrefix( )
        {
            return _strLiteralPrefix;
        }

        /**
         * @return the keys of the header matchings of the route (see {@link RouteOrderService#headerKey})
         */
        public List<String> getHeaderKeys( )
        {
            return _headerKeys;
        }

        public int getAutomaticPriority( )
        {
            return _nAutomaticPriority;
        }

        /**
         * @return true if the priority was set on the route order page
         */
        public boolean isForced( )
        {
            return _resource.getPriority( ) != null;
        }

        public int getPosition( )
        {
            return _nPosition;
        }

        void setPosition( final int nPosition )
        {
            _nPosition = nPosition;
        }

        public List<RouteWarning> getWarnings( )
        {
            return _warnings;
        }
    }

    /**
     * A route tested before another one that may take its requests.
     */
    public static final class RouteWarning
    {
        /** Kinds of warning */
        public enum Type
        {
            /** the other route, tested first, takes all the requests of this one */
            HIDDEN,
            /** the other route, tested first, may take requests of this one (regular expression) */
            MAYBE_HIDDEN,
            /** same priority: the gateway does not guarantee which one is tested first */
            SAME_PRIORITY
        }

        private final Type _type;
        private final RouteOrderEntry _other;

        RouteWarning( final Type type, final RouteOrderEntry other )
        {
            _type = type;
            _other = other;
        }

        public String getType( )
        {
            return _type.name( );
        }

        public RouteOrderEntry getOther( )
        {
            return _other;
        }
    }
}
